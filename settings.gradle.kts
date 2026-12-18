pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://maven.mozilla.org/maven2/") {
            content { includeGroup("org.mozilla.geckoview") }
        }
    }
}

rootProject.name = "instalador-pwa"
include(":app")     // el navegador
include(":core")    // navegador interno compartido (WebHost)
include(":pwa")     // plantilla de la app instalada (se parcha en el teléfono)
include(":apkkit")  // parche de manifest + zip + firma (JVM puro, con pruebas)
include(":chatgpt") // acceso a la web oficial en el navegador de Android
