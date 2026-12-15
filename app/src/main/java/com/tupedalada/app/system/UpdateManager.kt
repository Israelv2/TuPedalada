package com.tupedalada.app.system

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.tupedalada.app.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Actualización desde la propia app (pantalla 20), sin tienda:
 * 1. Busca la última versión publicada en GitHub (Releases del repositorio) o usa un .apk elegido.
 * 2. Comprueba: mismo paquete, misma firma que la app instalada, versión superior, Android compatible
 *    y huella SHA-256 (si la versión publicada la incluye).
 * 3. Hace una copia de seguridad automática y entrega la APK al instalador de Android
 *    (que pide confirmación al usuario). La base de datos se conserva.
 */
class UpdateManager(private val context: Context, private val backup: BackupManager) {

    data class Release(val version: String, val notes: String, val apkUrl: String, val sha256Url: String?, val sizeBytes: Long)

    data class Check(
        val ok: Boolean,
        val packageOk: Boolean,
        val signatureOk: Boolean,
        val versionOk: Boolean,
        val sdkOk: Boolean,
        val hashOk: Boolean?,
        val versionName: String?,
        val versionCode: Long?,
        val sha256: String,
        val message: String,
    )

    /** Última versión publicada en GitHub (null si no hay ninguna). */
    fun latestRelease(): Release? {
        val conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "TuPedalada-Android")
        }
        try {
            if (conn.responseCode == 404) return null
            if (conn.responseCode !in 200..299) throw java.io.IOException("GitHub respondió ${conn.responseCode}")
            val o = JSONObject(conn.inputStream.bufferedReader().readText())
            val assets = o.getJSONArray("assets")
            var apk: JSONObject? = null; var sha: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i); val n = a.getString("name")
                if (n.endsWith(".apk")) apk = a
                if (n.endsWith(".apk.sha256")) sha = a.getString("browser_download_url")
            }
            val a = apk ?: return null
            return Release(o.getString("tag_name").removePrefix("v"), o.optString("body"), a.getString("browser_download_url"), sha, a.optLong("size"))
        } finally { conn.disconnect() }
    }

    /** ¿La versión publicada es más nueva que la instalada? Compara 1.2.3 número a número. */
    fun isNewer(remote: String, local: String = BuildConfig.VERSION_NAME): Boolean = compareVersions(remote, local) > 0

    fun download(r: Release, onProgress: (Float) -> Unit): Pair<File, String?> {
        val f = File(context.cacheDir, "actualizacion.apk")
        val conn = (URL(r.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 60_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "TuPedalada-Android")
        }
        try {
            if (conn.responseCode !in 200..299) throw java.io.IOException("Descarga fallida (${conn.responseCode})")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.sizeBytes
            conn.inputStream.use { input ->
                f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024); var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
        } finally { conn.disconnect() }
        val expected = r.sha256Url?.let { url ->
            runCatching {
                val c = (URL(url).openConnection() as HttpURLConnection).apply { instanceFollowRedirects = true; setRequestProperty("User-Agent", "TuPedalada-Android") }
                try { c.inputStream.bufferedReader().readText().trim().take(64) } finally { c.disconnect() }
            }.getOrNull()
        }
        return f to expected
    }

    /** Copia a la caché un .apk elegido por el usuario. */
    fun copyFromUri(uri: Uri): File {
        val f = File(context.cacheDir, "actualizacion.apk")
        context.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
        return f
    }

    fun verify(apk: File, expectedSha256: String?): Check {
        val pm = context.packageManager
        val sha = apk.inputStream().use { input ->
            val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        val info: PackageInfo? = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        if (info == null) return Check(false, false, false, false, false, null, null, null, sha, "El archivo no es una APK válida.")
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val packageOk = info.packageName == context.packageName
        val signatureOk = certs(info) == certs(installed) && certs(info).isNotEmpty()
        val code = info.longVersionCode
        val versionOk = code > installed.longVersionCode
        val minSdk = info.applicationInfo?.minSdkVersion ?: 0
        val sdkOk = minSdk <= Build.VERSION.SDK_INT
        val hashOk = expectedSha256?.let { it.equals(sha, ignoreCase = true) }
        val ok = packageOk && signatureOk && versionOk && sdkOk && hashOk != false
        val msg = when {
            !packageOk -> "Es otra aplicación (${info.packageName})."
            !signatureOk -> "La firma no coincide con la de la app instalada. No se instalará para proteger tus datos."
            !versionOk -> "No es más nueva que la instalada (${installed.versionName})."
            !sdkOk -> "Necesita una versión de Android más reciente."
            hashOk == false -> "La huella SHA-256 no coincide con la publicada: el archivo está dañado o alterado."
            else -> "Todo correcto."
        }
        return Check(ok, packageOk, signatureOk, versionOk, sdkOk, hashOk, info.versionName, code, sha, msg)
    }

    private fun certs(p: PackageInfo): Set<String> {
        val si = p.signingInfo ?: return emptySet()
        val signers = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        return signers.orEmpty().map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettings(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Copia de seguridad y entrega al instalador de Android. */
    fun install(apk: File) {
        backup.createAuto("antes_de_actualizar")
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("tupedalada.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; session.fsync(out) }
            val intent = Intent(context, InstallResultReceiver::class.java)
            val pi = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(pi.intentSender)
        }
    }

    companion object {
        const val RELEASES_API = "https://api.github.com/repos/Israelv2/TuPedalada/releases/latest"

        fun compareVersions(a: String, b: String): Int {
            val pa = a.split('.', '-').mapNotNull { it.toIntOrNull() }
            val pb = b.split('.', '-').mapNotNull { it.toIntOrNull() }
            for (i in 0 until maxOf(pa.size, pb.size)) {
                val x = pa.getOrElse(i) { 0 }; val y = pb.getOrElse(i) { 0 }
                if (x != y) return x.compareTo(y)
            }
            return 0
        }
    }
}

/** Recibe el resultado del instalador; si Android pide confirmación, abre su diálogo. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { context.startActivity(it) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Error desconocido"
                context.getSharedPreferences("updates", Context.MODE_PRIVATE).edit().putString("last_error", msg).apply()
            }
        }
    }
}
