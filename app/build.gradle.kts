plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.tupedalada.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tupedalada.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 20
        versionName = "2.0.0"
        vectorDrawables { useSupportLibrary = true }
        // MapLibre trae librerías nativas: solo las de los teléfonos actuales (32 y 64 bits ARM).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    lint {
        // Los avisos de lint no deben impedir generar la APK; se revisan en el informe.
        checkReleaseBuilds = false
        abortOnError = false
    }

    // Firma fija de las betas: el almacén de claves NO está en el repositorio; GitHub Actions lo
    // reconstruye desde los secretos BETA_KEYSTORE_B64 y BETA_KEYSTORE_PASSWORD. Sin ellos se usa
    // la firma de depuración por defecto (y Android no deja instalar encima de otra versión).
    val betaKeystore = System.getenv("BETA_KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (betaKeystore != null) create("beta") {
            storeFile = betaKeystore
            storePassword = System.getenv("BETA_KEYSTORE_PASSWORD")
            keyAlias = "tupedalada-beta"
            keyPassword = System.getenv("BETA_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-debug"
            if (betaKeystore != null) signingConfig = signingConfigs.getByName("beta")
        }
        release {
            // Decisión del usuario (13/11/2026): la versión definitiva conserva la identidad y la firma
            // de la beta para instalarse encima sin perder datos y actualizarse desde la propia app.
            applicationIdSuffix = ".beta"
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (betaKeystore != null) signingConfig = signingConfigs.getByName("beta")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    // Mapas: MapLibre (código abierto) con teselas de OpenStreetMap vía OpenFreeMap, sin clave.
    implementation("org.maplibre.gl:android-sdk:11.5.1")
    // Salud diaria (peso, FC, pasos, sueño, hidratación) que Garmin Connect escribe en Health Connect.
    implementation("androidx.health.connect:connect-client:1.1.0")
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    // org.json real para las pruebas (en Android lo aporta el sistema).
    testImplementation("org.json:json:20240303")
}
