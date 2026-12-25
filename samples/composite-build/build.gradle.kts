plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.root")
}

dependencies {
  buildReport(project(":app"))
  buildReport("dev.fnc314.samples:included-sample:1.0")
}