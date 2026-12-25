pluginManagement {
  resolutionStrategy {
    eachPlugin {
      if (requested.id.id.startsWith("dev.fnc314.gradle.plugins.build-viewer.")) {
        useVersion("1.2.0")
      }
    }
  }
  repositories {
    gradlePluginPortal()
    mavenCentral()
  }
}

plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.settings")
}

rootProject.name = "basic-sample"

include(":app")