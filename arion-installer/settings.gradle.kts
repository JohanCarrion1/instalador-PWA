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
    }
}

rootProject.name = "instalador-pwa"
include(":installer")     // el navegador
include(":core")    // navegador interno compartido (WebHost)
include(":pwa")     // plantilla de la app instalada (se parcha en el teléfono)
include(":apkkit")  // parche de manifest + zip + firma (JVM puro, con pruebas)
