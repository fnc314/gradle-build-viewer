plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.root")
}

dependencies {
  buildReport(project(":app"))
}