plugins { `kotlin-dsl` }

repositories {
    google()
    mavenCentral()
}

dependencies {
    implementation("com.android.tools.build:gradle-api:9.1.1")   // keep equal to the AGP version in the root build
    implementation("org.ow2.asm:asm-commons:9.7")
}
