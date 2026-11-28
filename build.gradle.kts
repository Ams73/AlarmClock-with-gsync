plugins {
    alias(libs.plugins.android.application) apply false
    // Declaring the Kotlin JVM plugin here also pins the Kotlin version used by
    // AGP's built-in Kotlin support in :app.
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.google.services) apply false
}
