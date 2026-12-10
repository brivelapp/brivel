plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    // serializer<T>() de jsonSaver (Components.kt) resuelto al compilar, sin reflexión: la versión con R8 no depende de ella
    alias(libs.plugins.kotlinSerialization)
}

android {
    namespace = "app.brivel.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.brivel"
        minSdk = 28  // Health Connect
        targetSdk = 36
        // Versión 0.<menor>.<compilación>: la menor, a mano en VERSION; la compilación, la del CI (siempre sube)
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionCode = build
        versionName = "${rootProject.file("VERSION").readText().trim()}.$build"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true  // Robolectric dibuja con los recursos de verdad (fuentes, iconos)
        unitTests.all { it.systemProperty("roborazzi.test.record", "true") }  // guardar las capturas, no compararlas
    }

    // El CI firma con una clave fija (secreto de GitHub): si no, cada versión de prueba choca con la anterior al instalarla
    signingConfigs {
        getByName("debug") {
            System.getenv("BRIVEL_KEYSTORE")?.let {
                storeFile = file(it)
                storePassword = System.getenv("BRIVEL_KEYSTORE_PASSWORD")
                keyAlias = "brivel"
                keyPassword = System.getenv("BRIVEL_KEYSTORE_PASSWORD")
            }
        }
        // Clave de subida a Google Play (docs/PUBLICAR.md): Play comprueba con ella que el AAB es nuestro y vuelve a firmar
        // la app con la clave que guarda Google. Solo en el CI con sus secretos; un PKCS12 tiene una sola contraseña
        System.getenv("BRIVEL_UPLOAD_KEYSTORE")?.let {
            create("upload") {
                storeFile = file(it)
                storePassword = System.getenv("BRIVEL_UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BRIVEL_UPLOAD_KEY_ALIAS")
                keyPassword = System.getenv("BRIVEL_UPLOAD_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sin la clave de subida (en local, en forks), con la de depuración: sirve para probar la versión con R8 en el
            // móvil, y Play la rechaza
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.kotlinx.serialization.json)  // borradores guardables (jsonSaver en Components.kt); ya llega con :shared
    testImplementation(kotlin("test-junit"))  // tests de la JVM de lo que no necesita un móvil (src/test)
    // Las pantallas de verdad dibujadas en la JVM, con capturas, sin emulador (PantallasTest.kt)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.ktor.client.mock)
    debugImplementation(libs.compose.ui.test.manifest)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.health.connect)
    debugImplementation(libs.compose.ui.tooling)
}
