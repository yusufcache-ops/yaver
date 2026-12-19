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
        // Piper sesleri için sherpa-onnx yalnız JitPack'te
        maven("https://jitpack.io") { content { includeGroup("com.github.k2-fsa") } }
    }
}

rootProject.name = "Yaver"
include(":app")
