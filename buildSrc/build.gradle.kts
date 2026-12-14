plugins { `kotlin-dsl` }

repositories {
    google()
    mavenCentral()
}

dependencies {
    // The AGP version lives HERE now (root build.gradle.kts applies the plugin without a version).
    implementation("com.android.tools.build:gradle:9.1.1")
    implementation("org.ow2.asm:asm-commons:9.7")

    // AGP 9's built-in Kotlin defaults to 2.2.x. The embedded compiler is 2.4.x, whose metadata a 2.2 compiler rejects.
    // Putting a newer KGP on the build classpath makes the built-in Kotlin use it. Keep both equal to Config.KOTLIN.
    implementation("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.10")
    implementation("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.4.10")
}
