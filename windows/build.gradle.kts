plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
}
kotlin { jvmToolchain(17) }
// Android ka AI logic bina badle reuse hota hai
sourceSets.main {
    kotlin.srcDir("../app/src/main/java")
    kotlin.include("win/**", "**/Providers.kt", "**/Engine.kt", "**/ContentFilter.kt")
}
dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    implementation("net.java.dev.jna:jna-platform:5.14.0")
}
compose.desktop.application {
    mainClass = "win.MainKt"
    nativeDistributions {
        packageName = "WyrixBook"
        packageVersion = "1.0.0"
        modules("jdk.unsupported", "jdk.crypto.ec")
    }
}
