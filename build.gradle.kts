// Plugin versions: AGP / KGP mirror upstream mpv-android and are proven by the PoC build.
// Compose compiler plugin and KSP were added for the full app; versions chosen from official
// release notes (see docs/01-environment.md).
buildscript {
    repositories {
        mavenCentral()
        google()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:9.2.1")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.2.21")
        // Same version as Kotlin, as required by the Compose compiler Gradle plugin.
        classpath("org.jetbrains.kotlin.plugin.compose:org.jetbrains.kotlin.plugin.compose.gradle.plugin:2.2.21")
        // KSP 2.3.x is decoupled from the Kotlin version (needs KGP >= 2.2.10, AGP 9 built-in Kotlin ok).
        classpath("com.google.devtools.ksp:symbol-processing-gradle-plugin:2.3.13")
    }
}

allprojects {
    repositories {
        mavenCentral()
        google()
    }
}
