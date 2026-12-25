import org.gradle.plugin.compatibility.compatibility

plugins {
  alias(libs.plugins.buildviewer.kotlin.plugin)
  alias(libs.plugins.buildviewer.dokka)
  alias(libs.plugins.buildviewer.detekt)
  alias(libs.plugins.buildviewer.publishing)
}

group = rootProject.property("group").toString()
version = libs.versions.project.get()

dependencies {
  gradleApi()
  api(libs.kotlinx.serialization.json)
  testImplementation(libs.kotlin.test)
  testImplementation(libs.konsist)
  testImplementation(gradleTestKit())
}

gradlePlugin {
  website.set("https://gradle-build-viewer.fnc314.dev/")
  vcsUrl.set("https://github.com/fnc314/gradle-build-viewer.git")

  val pluginTags = listOf(
    "build-viewer",
    "project-details",
    "dependency-viewer",
    "plugin-analyzer",
    "extension-record",
    "task-lists",
  )

  plugins {
    create("build-viewer-settings") {
      id = "dev.fnc314.gradle.plugins.build-viewer.settings"
      displayName = "Build Viewer Settings Plugin"
      description = "Captures composite includeBuild topology and optionally auto-applies project build reporting."
      tags.set(pluginTags)
      implementationClass = "dev.fnc314.gradle.plugins.buildviewer.settings.BuildViewerSettingsPlugin"
      compatibility {
        features {
          configurationCache = true
          isolatedProjects = true
        }
      }
    }
    create("build-viewer-project") {
      id = "dev.fnc314.gradle.plugins.build-viewer.project"
      displayName = "Build Viewer Project Plugin"
      description = "Self-reports project Gradle properties, plugins, extensions, dependencies, and tasks as JSON."
      tags.set(pluginTags)
      implementationClass = "dev.fnc314.gradle.plugins.buildviewer.project.ProjectBuildReportPlugin"
      compatibility {
        features {
          configurationCache = true
          isolatedProjects = true
        }
      }
    }
    create("build-viewer-root") {
      id = "dev.fnc314.gradle.plugins.build-viewer.root"
      displayName = "Build Viewer Root Plugin"
      description = "Collects project build reports across included builds and serves them over loopback HTTP."
      tags.set(pluginTags)
      implementationClass = "dev.fnc314.gradle.plugins.buildviewer.project.RootBuildReportPlugin"
      compatibility {
        features {
          configurationCache = true
          isolatedProjects = true
        }
      }
    }
  }
}
