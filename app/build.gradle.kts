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
        versionCode = 39
        versionName = "12.4"
        buildConfigField("String", "DRIVE_API_KEY", "\"${driveProps.getProperty("DRIVE_API_KEY", "")}\"")
        // Carpeta de Drive que la app usa sola, sin pegar el enlace (opcional).
        // Correos con rol de administrador, separados por coma (opcional). Drive sigue mandando: sin permiso de edición no se puede cambiar nada.
        buildConfigField("String", "ADMIN_EMAILS", "\"${driveProps.getProperty("ADMIN_EMAILS", "")}\"")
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
    // Iniciar sesión con Google (cuenta y modo administrador de la música online).
    implementation(libs.play.services.auth)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Lista personal de correcciones de la música online (tools/correcciones-musica.csv, ignorada por git):
// si existe, viaja dentro de la app como asset. Si no, la app funciona igual sin correcciones.
val correctionsDir = layout.buildDirectory.dir("generated/onlineCorrections").get().asFile
val copyOnlineCorrections by tasks.registering(Copy::class) {
    from(rootProject.file("tools")) { include("correcciones-musica.csv") }
    into(correctionsDir)
    rename { "online_corrections.csv" }
}
android.sourceSets.getByName("main").assets.srcDir(correctionsDir)
tasks.named("preBuild") { dependsOn(copyOnlineCorrections) }
