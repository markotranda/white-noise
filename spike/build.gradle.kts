buildscript {
    // AGP 9 has built-in Kotlin; this pins the Kotlin compiler version it uses.
    dependencies { classpath(libs.kotlin.gradle.plugin) }
}
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
