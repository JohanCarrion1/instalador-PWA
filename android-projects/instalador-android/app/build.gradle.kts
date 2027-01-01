import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import javax.inject.Inject

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.johancarrion.instaladorpwa"
    compileSdkVersion("android-37.2")

    defaultConfig {
        applicationId = "com.johancarrion.arion"
        minSdk = 26
        targetSdk = 34
        versionCode = providers.gradleProperty("arionVersionCode").map { it.toInt() }.getOrElse(2)
        versionName = "1.4.1"
        if (providers.gradleProperty("arionArm64").orNull == "true") {
            ndk.abiFilters.add("arm64-v8a")
        }
    }

    packaging {
        jniLibs.useLegacyPackaging = true
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

dependencies {
    implementation(project(":apkkit"))
    implementation("org.mozilla.geckoview:geckoview:162.0.20261214154921")
    implementation(project(":core"))
    implementation("androidx.core:core:1.13.1")
}

abstract class PreparePwaTemplate : DefaultTask() {
    @get:InputFile
    abstract val template: RegularFileProperty

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun copyTemplate() {
        files.sync {
            from(template)
            rename { "pwa-template.apk" }
            into(assets)
        }
    }
}

val templateAssets = tasks.register<PreparePwaTemplate>("preparePwaTemplate") {
    dependsOn(":pwa:assembleRelease")
    template.set(project(":pwa").layout.buildDirectory.file("outputs/apk/release/pwa-release.apk"))
    assets.set(layout.buildDirectory.dir("generated/pwaTemplate"))
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(templateAssets, PreparePwaTemplate::assets)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
