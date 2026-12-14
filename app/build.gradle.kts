import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationScope

// app/build.gradle.kts
// Assumes the root project declares (apply false):
//   com.android.application                  9.1.1+   (AGP 9 has built-in Kotlin: do NOT apply kotlin-android)
//   org.jetbrains.kotlin.plugin.compose      2.4.10   (must equal the embedded compiler version below)
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val kotlinVersion = "2.4.10"

android {
    namespace = "dev.forge"
    compileSdk = 37               // Compose 1.12 requires compileSdk 37 + AGP 9

    defaultConfig {
        applicationId = "dev.forge"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }

    // Fixed signature for every CI build. Without this each GitHub run signs with a fresh random key,
    // Android refuses to update in place, you must uninstall, and the downloaded toolchain cache is lost.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "debug"
            keyPassword = "android"
            storeType = "pkcs12"
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            // The embedded Kotlin compiler needs its META-INF/extensions + services at runtime. Do NOT exclude those.
            merges += setOf("META-INF/services/**")
            pickFirsts += setOf("META-INF/versions/**", "**/*.kotlin_builtins", "META-INF/*.kotlin_module")
            excludes += setOf(
                "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES",
                "META-INF/AL2.0", "META-INF/LGPL2.1", "DebugProbesKt.bin",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xskip-metadata-version-check")   // belt and braces if the built-in Kotlin stays older than the embedded compiler
    }
}

androidComponents {
    onVariants { variant ->
        // java.lang.management -> javx.lang.management (see buildSrc + src/main/java/javx)
        variant.instrumentation.transformClassesWith(RelocateManagement::class.java, InstrumentationScope.ALL) {}
        variant.instrumentation.setAsmFramesComputationMode(FramesComputationMode.COPY_FRAMES)
    }
}

dependencies {
    // --- the host UI ---
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.compose.ui:ui:1.12.1")
    implementation("androidx.compose.foundation:foundation:1.12.1")
    implementation("androidx.compose.material3:material3:1.5.0")

    // --- the toolchain that ships INSIDE the apk (AGP dexes these, which is the only way ART can run them) ---
    implementation("org.jetbrains.kotlin:kotlin-compiler-embeddable:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-compose-compiler-plugin-embeddable:$kotlinVersion")
    implementation("com.android.tools:r8:9.1.+")                    // D8. UNVERIFIED: pin to a real 9.x from maven.google.com
    implementation("com.android.tools.build:apksig:9.1.1")           // APK v2/v3 signing. Match your AGP version.
    implementation("org.jetbrains.intellij.deps:trove4j:1.0.20200330")  // IntelliJ core inside the compiler: gnu.trove.*, not shaded, not pulled in transitively
    implementation("javax.xml.stream:stax-api:1.0-2")                // Android has no javax.xml.stream; the compiler's XML parser (Woodstox) needs it
    implementation("org.bouncycastle:bcpkix-jdk18on:1.80")           // self-signed cert generation (no sun.security on Android)
}
