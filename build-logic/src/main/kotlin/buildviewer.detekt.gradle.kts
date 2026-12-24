import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
  id("dev.detekt")
}

private val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

detekt {
  buildUponDefaultConfig = true
  parallel = true
  config.setFrom(
    fileTree(rootProject.layout.projectDirectory.dir("config/detekt")) {
      include("detekt-*.yml")
    },
  )
}

dependencies {
  detektPlugins(libs.findLibrary("detekt-rules-ktlint-wrapper").get())
}
