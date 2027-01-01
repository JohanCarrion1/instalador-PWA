plugins {
    id("com.android.application")
}

android {
    namespace = "com.johancarrion.chatgptweb"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.johancarrion.chatgptweb"
        minSdk = 26
        targetSdk = 34
        versionCode = providers.gradleProperty("pwaVersion").map { it.toInt() }.getOrElse(1)
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core"))
    implementation("androidx.browser:browser:1.8.0")
}
