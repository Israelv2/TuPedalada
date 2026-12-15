package com.tupedalada.app.system

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.tupedalada.app.data.db.AppDatabase
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Copias de seguridad cifradas (.tpbak): base de datos + archivos originales importados + fotos.
 *
 * - Exportadas: AES-256-GCM con clave derivada de una contraseña del usuario (PBKDF2, 200 000
 *   iteraciones). Se pueden restaurar en otro teléfono.
 * - Automáticas (antes de actualizar y semanales): AES-256-GCM con una clave de Android Keystore;
 *   solo se pueden restaurar en este teléfono.
 *
 * No incluyen el PIN ni la clave de Garmin.
 */
class BackupManager(private val context: Context) {
    private val autoDir get() = File(context.filesDir, "copias").apply { mkdirs() }

    data class Info(val file: File, val createdAt: Long, val sizeBytes: Long)

    fun autoBackups(): List<Info> = autoDir.listFiles { f -> f.name.endsWith(".tpbak") }.orEmpty()
        .sortedByDescending { it.lastModified() }.map { Info(it, it.lastModified(), it.length()) }

    /** Copia automática cifrada con la clave del teléfono. Conserva las últimas [keep]. */
    fun createAuto(reason: String, keep: Int = 5): File {
        val f = File(autoDir, "auto_${System.currentTimeMillis()}_$reason.tpbak")
        f.outputStream().use { out -> writeEncrypted(out, MODE_DEVICE, null) }
        autoBackups().drop(keep).forEach { it.file.delete() }
        return f
    }

    fun export(target: Uri, password: CharArray) {
        context.contentResolver.openOutputStream(target)!!.use { out -> writeEncrypted(out, MODE_PASSWORD, password) }
    }

    /** Restaura una copia. Después hay que reiniciar la app (lo hace la pantalla). */
    fun restore(input: InputStream, password: CharArray?) {
        val tmp = File(context.cacheDir, "restore_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val din = DataInputStream(input)
            val magic = ByteArray(5).also { din.readFully(it) }
            require(String(magic) == "TPBK1") { "No es una copia de Tu Pedalada" }
            val mode = din.readByte().toInt()
            val iv = ByteArray(12).also { din.readFully(it) }
            val key = when (mode) {
                MODE_PASSWORD -> {
                    val salt = ByteArray(16).also { din.readFully(it) }
                    passwordKey(requireNotNull(password) { "Hace falta la contraseña de la copia" }, salt)
                }
                MODE_DEVICE -> deviceKey()
                else -> throw IllegalArgumentException("Formato de copia desconocido")
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
            // Se descifra todo a un archivo temporal antes de tocar nada: si la contraseña es
            // incorrecta, GCM lo detecta y los datos actuales quedan intactos.
            val zipFile = File(tmp, "data.zip")
            try {
                CipherInputStream(din, cipher).use { cin -> zipFile.outputStream().use { cin.copyTo(it) } }
            } catch (e: Exception) {
                throw IllegalArgumentException("Contraseña incorrecta o copia dañada")
            }
            if (zipFile.length() == 0L) throw IllegalArgumentException("Contraseña incorrecta o copia dañada")
            val staged = File(tmp, "files").apply { mkdirs() }
            ZipInputStream(zipFile.inputStream()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val out = File(staged, e.name)
                    require(out.canonicalPath.startsWith(staged.canonicalPath)) { "Copia no válida" }
                    if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { zip.copyTo(it) } }
                }
            }
            val dbFile = File(staged, "db/${AppDatabase.NAME}")
            require(dbFile.exists()) { "La copia no contiene la base de datos" }
            // Copia de seguridad del estado actual antes de sustituirlo.
            runCatching { createAuto("antes_de_restaurar") }
            AppDatabase.closeInstance()
            val dbTarget = context.getDatabasePath(AppDatabase.NAME)
            listOf("", "-wal", "-shm").forEach { File(dbTarget.path + it).delete() }
            dbFile.copyTo(dbTarget, overwrite = true)
            listOf("originales", "fotos").forEach { d ->
                val src = File(staged, d)
                if (src.exists()) src.copyRecursively(File(context.filesDir, d), overwrite = true)
            }
        } finally {
            tmp.deleteRecursively()
        }
    }

    fun restoreAuto(f: File) = f.inputStream().use { restore(it, null) }

    private fun writeEncrypted(out: OutputStream, mode: Int, password: CharArray?) {
        AppDatabase.checkpoint(context)
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        out.write("TPBK1".toByteArray())
        out.write(mode)
        out.write(iv)
        val key = if (mode == MODE_PASSWORD) {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            out.write(salt)
            passwordKey(requireNotNull(password), salt)
        } else deviceKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        val cout = CipherOutputStream(NonClosing(out), cipher)
        ZipOutputStream(cout).use { zip ->
            fun add(f: File, name: String) {
                if (!f.exists() || f.isDirectory) return
                zip.putNextEntry(ZipEntry(name)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
            val db = context.getDatabasePath(AppDatabase.NAME)
            add(db, "db/${AppDatabase.NAME}")
            listOf("originales", "fotos").forEach { d ->
                File(context.filesDir, d).listFiles()?.forEach { add(it, "$d/${it.name}") }
            }
            zip.putNextEntry(ZipEntry("info.txt"))
            zip.write("Tu Pedalada · copia del ${java.time.LocalDateTime.now()}\n".toByteArray())
            zip.closeEntry()
        }
        out.flush()
    }

    private fun passwordKey(password: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(password, salt, 200_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    private fun deviceKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(false).setKeySize(256).build())
        return gen.generateKey()
    }

    /** Evita que cerrar el flujo cifrado cierre el destino antes de tiempo. */
    private class NonClosing(private val o: OutputStream) : java.io.FilterOutputStream(o) {
        override fun write(b: ByteArray, off: Int, len: Int) = o.write(b, off, len)
        override fun close() { flush() }
    }

    companion object {
        private const val MODE_PASSWORD = 1
        private const val MODE_DEVICE = 2
        private const val ALIAS = "tupedalada_backup"
    }
}
