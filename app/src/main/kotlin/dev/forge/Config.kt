package dev.forge

typealias Logger = (String) -> Unit

object Config {
    const val KOTLIN = "2.4.10"
    const val PLATFORM_PACKAGE = "platforms;android-36"   // source of android.jar
    const val MIN_SDK = 33
    const val JVM_TARGET = "17"

    val repos = listOf(
        "https://dl.google.com/dl/android/maven2/",
        "https://repo1.maven.org/maven2/",
    )

    /** What the *generated* apps compile against. Transitive deps are resolved automatically. */
    val seeds = listOf(
        "androidx.compose.material3:material3:1.5.0",
        "androidx.compose.foundation:foundation:1.12.1",
        "androidx.compose.ui:ui:1.12.1",
        "androidx.compose.runtime:runtime:1.12.1",
        "androidx.activity:activity-compose:1.12.0",
        "org.jetbrains.kotlin:kotlin-stdlib:$KOTLIN",
    )

    /** First one that exists in the host apk wins (package moved between Kotlin versions). */
    val composeRegistrars = listOf(
        "androidx.compose.compiler.plugins.kotlin.ComposePluginRegistrar",
        "org.jetbrains.kotlin.compose.compiler.plugin.ComposePluginRegistrar",
    )
}
