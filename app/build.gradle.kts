import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Clave de Google Drive (música online): va en drive.properties (en la raíz, ignorado por git)
// para no subirla a GitHub.
val driveProps = Properties().apply {
    rootProject.file("drive.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.mimusica.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.mimusica.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 30
        versionName = "10.0"
        buildConfigField("String", "DRIVE_API_KEY", "\"${driveProps.getProperty("DRIVE_API_KEY", "")}\"")
        // Carpeta de Drive que la app usa sola, sin pegar el enlace (opcional).
        buildConfigField("String", "DRIVE_FOLDER", "\"${driveProps.getProperty("DRIVE_FOLDER", "")}\"")
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    // Lee y escribe las etiquetas (título, artista, álbum) dentro de MP3, FLAC, M4A, OGG...
    implementation(libs.jaudiotagger)
    // Música online: reproducir por internet desde Google Drive.
    implementation(libs.androidx.media3.datasource)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
