plugins { `kotlin-dsl` }

repositories {
    google()
    mavenCentral()
}

dependencies {
    // The AGP version lives HERE now (root build.gradle.kts applies the plugin without a version).
    implementation("com.android.tools.build:gradle:9.1.1")
    implementation("org.ow2.asm:asm-commons:9.7")
}
