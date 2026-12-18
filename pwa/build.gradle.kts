plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Se pasan desde el workflow: -PpwaId=pwa.com.ejemplo.app -PpwaVersion=12
val mimoPreview = providers.gradleProperty("mimoPreview").orNull == "true"
val pwaId = if (mimoPreview) "pwa.com.xiaomimimo.aistudio.preview"
    else (findProperty("pwaId") as String?) ?: "pwa.example.app"
val pwaVersion = providers.gradleProperty("pwaVersion")
    .orElse(providers.gradleProperty("arionVersionCode"))
    .map { it.toInt() }
    .getOrElse(1)
val keystorePath: String? = System.getenv("KEYSTORE_PATH")

android {
    namespace = "com.johancarrion.pwashell"
    compileSdk = 34

    defaultConfig {
        applicationId = pwaId
        minSdk = 26
        targetSdk = 34
        versionCode = pwaVersion
        versionName = "1.0"
    }

    if (mimoPreview) {
        for (variant in listOf("debug", "release")) {
            sourceSets.getByName(variant) {
                assets.srcDir("src/mimo/assets")
                res.srcDir("src/mimo/res")
            }
        }
    }

    signingConfigs {
        if (keystorePath != null) {
            create("pwa") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = when {
                mimoPreview -> null
                keystorePath != null -> signingConfigs.getByName("pwa")
                else -> signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

dependencies {
    implementation(project(":core"))
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
