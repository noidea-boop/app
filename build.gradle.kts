// AGP 9 has built-in Kotlin: do NOT add org.jetbrains.kotlin.android here.
plugins {
    id("com.android.application") apply false   // version comes from buildSrc/build.gradle.kts
    id("org.jetbrains.kotlin.plugin.compose") apply false   // version comes from buildSrc/build.gradle.kts
}
