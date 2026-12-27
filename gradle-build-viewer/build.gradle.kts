import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.bundling.Jar
import org.gradle.plugin.compatibility.compatibility
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import javax.inject.Inject

plugins {
  alias(libs.plugins.buildviewer.kotlin.plugin)
  alias(libs.plugins.buildviewer.dokka)
  alias(libs.plugins.buildviewer.detekt)
  alias(libs.plugins.buildviewer.publishing)
}

group = rootProject.property("group").toString()
version = libs.versions.project.get()

kotlin {
  @OptIn(ExperimentalAbiValidation::class)
  abiValidation {
    referenceDumpDir = layout.projectDirectory.dir("api")
  }
}

val cliRuntime: Configuration =
  configurations.create("cliRuntime") {
    description = "Runtime dependencies bundled into the standalone executable CLI JAR without gradleApi()."
    isCanBeConsumed = false
    isCanBeResolved = true
  }

dependencies {
  gradleApi()
  api(libs.kotlinx.serialization.json)
  implementation(libs.clikt)
  implementation(libs.mordant)
  implementation(libs.mordant.jna)
  cliRuntime(libs.kotlinx.serialization.json)
  cliRuntime(libs.clikt)
  cliRuntime(libs.mordant)
  cliRuntime(libs.mordant.jna)
  testImplementation(libs.kotlin.test)
  testImplementation(libs.konsist)
  testImplementation(gradleTestKit())
}

// Exclude FFM provider which fails at runtime on getStdinTermios()
configurations.all {
  exclude(group = "com.github.ajalt.mordant", module = "mordant-jvm-ffm-jvm")
}

val mainClassName = "dev.fnc314.gradle.plugins.buildviewer.cli.MainKt"

tasks.named<Jar>("jar") {
  manifest {
    attributes("Main-Class" to mainClassName)
  }
}

abstract class ExecutableCliJarTask : Jar() {
  @get:Inject
  abstract val archiveOperations: ArchiveOperations

  @get:Classpath
  abstract val runtimeClasspath: ConfigurableFileCollection

  init {
    from(
      runtimeClasspath.elements.map { locations ->
        locations.map { location ->
          val file = location.asFile
          if (file.isDirectory) file else archiveOperations.zipTree(file)
        }
      },
    ) {
      exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class")
    }
  }
}

val cliExecutableJar =
  tasks.register<ExecutableCliJarTask>("cliExecutableJar") {
    group = "build"
    description = "Assembles a standalone executable CLI JAR without gradleApi()."
    archiveClassifier.set("cli")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
      attributes(
        "Main-Class" to mainClassName,
        "Enable-Native-Access" to "ALL-UNNAMED",
      )
    }
    dependsOn(tasks.named("classes"))
    from(sourceSets.main.get().output)
    runtimeClasspath.from(cliRuntime)
  }

tasks.named("assemble") {
  dependsOn(cliExecutableJar)
}

val cachedTestTask = tasks.named<Test>("test")
cachedTestTask.configure {
  filter {
    excludeTestsMatching("*Konsist*")
  }
}

val konsistTest =
  tasks.register<Test>("konsistTest") {
    group = "verification"
    description = "Runs Konsist standards and architecture tests (never cached)."
    testClassesDirs = cachedTestTask.get().testClassesDirs
    classpath = cachedTestTask.get().classpath
    useJUnitPlatform()
    filter {
      includeTestsMatching("*Konsist*")
    }
    outputs.upToDateWhen { false }
    outputs.cacheIf { false }
  }

tasks.named("check") {
  dependsOn(konsistTest)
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
      description = "Collects project build reports across included builds, serves them over loopback HTTP, and launches the interactive terminal viewer."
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
