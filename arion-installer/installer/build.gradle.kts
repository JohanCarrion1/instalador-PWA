plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.johancarrion.instaladorpwa"
    compileSdk = 34
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

val apkSigningLibrary by configurations.creating
dependencies {
    implementation(project(":apkkit"))
    implementation("androidx.core:core:1.13.1")
    apkSigningLibrary("com.android.tools.build:apksig:8.5.2")
}

tasks.register<Sync>("stageForChromium") {
    dependsOn("assembleRelease", ":apkkit:jar", ":pwa:assembleRelease")
    val bundle = layout.buildDirectory.file("outputs/aar/installer-release.aar")
    from({ zipTree(bundle.get().asFile).matching { include("classes.jar") } }) {
        rename("classes.jar", "arion-installer.jar")
    }
    from(project(":apkkit").layout.buildDirectory.file("libs/apkkit.jar")) { rename { "arion-apkkit.jar" } }
    from(apkSigningLibrary) { rename { "arion-apksig.jar" } }
    from(project(":pwa").layout.buildDirectory.file("outputs/apk/release/pwa-release.apk")) {
        rename { "arion-pwa-template.apk" }
    }
    into(layout.buildDirectory.dir("chromium"))
}
