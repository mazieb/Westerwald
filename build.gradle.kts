plugins {
    alias(libs.plugins.android.application) apply false
    // Kotlin steckt seit AGP 9 im Android-Plugin. Diese Zeile legt nur die Kotlin-Version fest.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.roborazzi) apply false
}
