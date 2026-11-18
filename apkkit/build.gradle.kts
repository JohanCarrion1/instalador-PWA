plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    kotlinOptions.jvmTarget = "17"
}

dependencies {
    api("com.android.tools.build:apksig:8.5.2")
    testImplementation("junit:junit:4.13.2")
}

// Las pruebas parchan y firman la plantilla real (:pwa) y dejan el resultado para revisarlo con aapt2/zipalign.
tasks.test {
    dependsOn(":pwa:assembleRelease")
    systemProperty("template.dir", project(":pwa").layout.buildDirectory.dir("outputs/apk/release").get().asFile.absolutePath)
    systemProperty("apk.out", layout.buildDirectory.dir("test-out").get().asFile.absolutePath)
    testLogging { events("passed", "failed"); showStandardStreams = true }
}
