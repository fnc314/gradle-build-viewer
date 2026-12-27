pluginManagement {
  includeBuild("build-logic")
  repositories {
    gradlePluginPortal()
    mavenCentral()
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
  repositories {
    mavenCentral()
    gradlePluginPortal()
  }
}

rootProject.name = "gradle-build-viewer-root"

include(":gradle-build-viewer")
