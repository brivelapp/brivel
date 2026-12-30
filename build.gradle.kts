// Apps nativas sin servidor (docs/VISION.md §7): núcleo compartido en Kotlin Multiplatform, Android en Compose, iOS en SwiftUI
plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.androidKmpLibrary) apply false
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.detekt)
}

// Análisis estático del Kotlin de las apps y el núcleo (./gradlew detekt). Lo que ya había está en la línea base:
// solo falla lo nuevo. Detekt no avisa de lo que se arregla: al arreglar algo de la lista, regenérala con
// ./gradlew detektBaseline y comprueba en el diff que solo quita líneas.
detekt {
    source.setFrom("shared/src", "androidApp/src")
    config.setFrom("config/detekt.yml")
    buildUponDefaultConfig = true
    baseline = file("config/detekt-baseline.xml")
    parallel = true
}

// Las herramientas con que se prueban los tests en JavaScript (no llegan a la app): las versiones sin fallos conocidos
// que el plugin de Kotlin aún no pide. Al subir Kotlin, probar a quitarlas (./gradlew kotlinUpgradeYarnLock)
plugins.withType<org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin> {
    the<org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootExtension>().apply {
        mapOf("cross-spawn" to "7.1.1", "engine.io" to "6.6.13", "serialize-javascript" to "7.1.3", "ws" to "8.23.0",
            "terser" to "5.51.3", "ua-parser-js" to "0.7.42", "diff" to "8.0.3").forEach { (name, version) -> resolution(name, version) }
    }
}
