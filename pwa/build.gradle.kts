plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Se pasan desde el workflow: -PpwaId=pwa.com.ejemplo.app -PpwaVersion=12
val preset = providers.gradleProperty("pwaPreset").orNull
    ?: "mimo".takeIf { providers.gradleProperty("mimoPreview").orNull == "true" }
val pwaId = when (preset) {
    "mimo" -> "pwa.com.xiaomimimo.aistudio.arion"
    "qwen" -> "pwa.ai.qwen.coder"
    "qwenChat" -> "pwa.ai.qwen.chat"
    "dola" -> "pwa.com.dola.chat"
    null -> providers.gradleProperty("pwaId").getOrElse("pwa.example.app")
    else -> error("Preset de PWA desconocido: $preset")
}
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

    if (preset != null) {
        for (variant in listOf("debug", "release")) {
            sourceSets.getByName(variant) {
                assets.srcDir("src/$preset/assets")
                res.srcDir("src/$preset/res")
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
                preset != null -> null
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
