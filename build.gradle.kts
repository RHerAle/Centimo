buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // ponytail: pin R8 with Kotlin 2.4.0 metadata support without upgrading AGP 8.13.2
        classpath("com.android.tools:r8:9.5.39")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
