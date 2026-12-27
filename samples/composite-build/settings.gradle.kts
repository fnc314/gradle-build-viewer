pluginManagement {
  resolutionStrategy {
    eachPlugin {
      if (requested.id.id.startsWith("dev.fnc314.gradle.plugins.build-viewer.")) {
        useVersion("3.1.1")
      }
    }
  }
  repositories {
    gradlePluginPortal()
    mavenCentral()
  }
  if (providers.gradleProperty("useLocalPlugin").isPresent) {
    includeBuild("../..")
  }
}

plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.settings")
}

buildViewer {
  autoApply.set(true)
}

rootProject.name = "composite-sample"

include(":app")
includeBuild("included-build")