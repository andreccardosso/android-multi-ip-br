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
        maven("https://jitpack.io")
        // Bibliotecas do motor que só existem em espelhos do antigo JCenter.
        maven("https://maven.aliyun.com/repository/jcenter") {
            content { includeGroupByRegex("me\\.weishu.*") }
        }
    }
}
rootProject.name = "AndroidMultiIPBR"
include(":app")
