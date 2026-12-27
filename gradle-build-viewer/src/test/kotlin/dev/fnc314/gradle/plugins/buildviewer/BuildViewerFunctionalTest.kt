package dev.fnc314.gradle.plugins.buildviewer

import dev.fnc314.gradle.plugins.buildviewer.model.BuildReportIndex
import dev.fnc314.gradle.plugins.buildviewer.model.WorkspaceBuildReport
import kotlinx.serialization.json.Json
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * End-to-end Gradle TestKit functional tests verifying settings, project, and root plugins.
 */
internal class BuildViewerFunctionalTest {
  /** Verifies single-project report collection produces a valid workspace JSON report. */
  @Test
  internal fun collectsProjectReportIntoWorkspaceReport(@TempDir projectDir: File) {
    File(projectDir, "settings.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.settings")
      }
      rootProject.name = "test-workspace"
      """.trimIndent(),
    )

    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.root")
        id("dev.fnc314.gradle.plugins.build-viewer.project")
      }
      group = "com.example"
      version = "1.2.3"

      dependencies {
        buildReport(project(":"))
      }
      """.trimIndent(),
    )

    val result =
      GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(":collectBuildReports", "--stacktrace")
        .build()

    assertEquals(TaskOutcome.SUCCESS, result.task(":collectBuildReports")?.outcome)

    val reportFile = File(projectDir, "build/reports/build-info/workspace-report.json")
    assertTrue(reportFile.isFile, "Expected workspace-report.json to be generated")

    val report = Json.decodeFromString<WorkspaceBuildReport>(reportFile.readText())
    assertEquals("test-workspace", report.workspaceName)
    assertEquals(1, report.projectCount)
    assertEquals("test-workspace", report.projects.single().name)
    assertEquals(":", report.projects.single().path)
    assertEquals("com.example", report.projects.single().group)
    assertEquals("1.2.3", report.projects.single().version)
    assertTrue("dev.fnc314.gradle.plugins.build-viewer.project" in report.projects.single().pluginIds)
  }

  /** Verifies Configuration Cache and Isolated Projects compatibility across repeated runs. */
  @Test
  internal fun supportsConfigurationCacheAndIsolatedProjects(@TempDir projectDir: File) {
    writeIsolatedProjectFixture(projectDir)

    val arguments =
      listOf(
        ":collectBuildReports",
        "--configuration-cache",
        "-Dorg.gradle.isolated-projects=true",
        "-Porg.gradle.test-property=retained",
        "-Porg.gradle.password=filtered",
        "--stacktrace",
      )

    val firstRun =
      GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(arguments)
        .build()

    assertEquals(TaskOutcome.SUCCESS, firstRun.task(":collectBuildReports")?.outcome)
    assertTrue(firstRun.output.contains("Configuration cache entry stored"), firstRun.output)
    val reportFile = File(projectDir, "build/reports/build-info/workspace-report.json")
    val report = Json.decodeFromString<WorkspaceBuildReport>(reportFile.readText())
    assertEquals("retained", report.projects.single().properties["org.gradle.test-property"])
    assertTrue("org.gradle.password" !in report.projects.single().properties)

    val secondRun =
      GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(arguments)
        .build()

    assertEquals(TaskOutcome.UP_TO_DATE, secondRun.task(":collectBuildReports")?.outcome)
    assertTrue(secondRun.output.contains("Reusing configuration cache"), secondRun.output)
  }

  /** Verifies `:viewBuildReport -PbuildReportSummary=true` prints a summary using `@TempDir`. */
  @Test
  internal fun viewBuildReportPrintsSummaryInNonInteractiveMode(@TempDir projectDir: File) {
    writeIsolatedProjectFixture(projectDir)

    val result =
      GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(":viewBuildReport", "-PbuildReportSummary=true", "--stacktrace")
        .build()

    assertEquals(TaskOutcome.SUCCESS, result.task(":viewBuildReport")?.outcome)
    assertTrue(result.output.contains("Gradle Workspace: isolated-workspace"), result.output)
    assertTrue(result.output.contains("Included builds: 0 | Builds: 1 | Projects: 1"), result.output)
  }

  /** Verifies applying the project plugin does not realize unrelated lazy tasks when reporting is not requested. */
  @Test
  internal fun doesNotRealizeUnrelatedTasksWhenReportNotRequested(@TempDir projectDir: File) {
    File(projectDir, "settings.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.settings")
      }
      rootProject.name = "lazy-workspace"
      """.trimIndent(),
    )

    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.project")
      }
      tasks.register("canaryExplosion") {
        error("Unrelated lazy task must not be realized when reportProjectBuildInfo is not requested")
      }
      """.trimIndent(),
    )

    val helpResult =
      GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments("help", "--configuration-cache", "--stacktrace")
        .build()

    assertEquals(TaskOutcome.SUCCESS, helpResult.task(":help")?.outcome)

    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.project")
      }
      tasks.register("lazySampleTask") {
        group = "verification"
        description = "Sample lazy task"
      }
      """.trimIndent(),
    )

    val reportResult =
      GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(":reportProjectBuildInfo", "--stacktrace")
        .build()

    assertEquals(TaskOutcome.SUCCESS, reportResult.task(":reportProjectBuildInfo")?.outcome)
    val reportJson = File(projectDir, "build/reports/build-info/project-report.json").readText()
    assertTrue(reportJson.contains("lazySampleTask"), reportJson)
    assertTrue(reportJson.contains("dev.fnc314.gradle.plugins.build-viewer.project"), reportJson)
  }

  /** Verifies `includedBuilds` topology survives `:clean :collectBuildReports` and Configuration Cache reuse after deleting `build/`. */
  @Test
  internal fun preservesIncludedBuildsTopologyAcrossCleanAndConfigurationCacheReuse(@TempDir projectDir: File) {
    writeCcCompositeFixture(projectDir)

    val firstRun = runGradle(projectDir, "clean", ":collectBuildReports", "--configuration-cache", "--stacktrace")
    assertEquals(TaskOutcome.SUCCESS, firstRun.task(":collectBuildReports")?.outcome)
    val reportFile = File(projectDir, "build/reports/build-info/workspace-report.json")
    val firstReport = Json.decodeFromString<WorkspaceBuildReport>(reportFile.readText())
    assertEquals(listOf("included-lib"), firstReport.includedBuilds.map { it.name })

    // Prime the CC entry for the :collectBuildReports task graph, then wipe build/ to verify CC reuse preserves topology.
    runGradle(projectDir, ":collectBuildReports", "--configuration-cache", "--stacktrace")
    File(projectDir, "build").deleteRecursively()
    val reuseRun = runGradle(projectDir, ":collectBuildReports", "--configuration-cache", "--stacktrace")

    assertEquals(TaskOutcome.SUCCESS, reuseRun.task(":collectBuildReports")?.outcome)
    assertTrue(reuseRun.output.contains("Reusing configuration cache"), reuseRun.output)
    val reusedReport = Json.decodeFromString<WorkspaceBuildReport>(reportFile.readText())
    assertEquals(listOf("included-lib"), reusedReport.includedBuilds.map { it.name })
  }

  private fun runGradle(projectDir: File, vararg args: String): org.gradle.testkit.runner.BuildResult = GradleRunner
    .create()
    .withProjectDir(projectDir)
    .withPluginClasspath()
    .withArguments(*args)
    .build()

  /** Verifies included-build name reconciliation, root-inclusive `autoApply`, cross-build GAV edges, and `-PbuildReportRoot`. */
  @Test
  internal fun reconcilesIncludedBuildIdentityAutoApplyAndCrossBuildDependencies(@TempDir projectDir: File) {
    writeCompositeMismatchFixture(projectDir)

    val collectResult =
      GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(":collectBuildReports", "--stacktrace")
        .build()

    assertEquals(TaskOutcome.SUCCESS, collectResult.task(":collectBuildReports")?.outcome)
    val reportFile = File(projectDir, "build/reports/build-info/workspace-report.json")
    val report = Json.decodeFromString<WorkspaceBuildReport>(reportFile.readText())
    val includedProject = report.projects.single { it.projectDir == "included-build" }
    assertEquals("included-build", includedProject.buildName)
    assertEquals(":included-build", includedProject.path)
    assertEquals(":included-build", includedProject.properties["path"])

    val index = BuildReportIndex(report)
    val incoming = index.incomingDependenciesOf(includedProject)
    assertEquals(1, incoming.size)
    assertEquals(":composite-mismatch:app", incoming.single().fromQualifiedId)
    assertTrue(incoming.single().isCompositeSubstitution)

    val scopedResult =
      GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(":collectBuildReports", "-PbuildReportRoot=included-build", "--stacktrace")
        .build()

    assertEquals(TaskOutcome.SUCCESS, scopedResult.task(":collectBuildReports")?.outcome)
    val scopedReport = Json.decodeFromString<WorkspaceBuildReport>(reportFile.readText())
    assertEquals(listOf("included-build"), scopedReport.projects.map { it.buildName })
    assertEquals(listOf("included-build"), scopedReport.includedBuilds.map { it.name })

    val standaloneResult =
      GradleRunner.create()
        .withProjectDir(File(projectDir, "included-build"))
        .withPluginClasspath()
        .withArguments(":reportProjectBuildInfo", "--stacktrace")
        .build()

    assertEquals(TaskOutcome.SUCCESS, standaloneResult.task(":reportProjectBuildInfo")?.outcome)
  }

  /** Verifies checked-in `samples/basic` and `samples/composite-build` execute cleanly against the local plugin checkout. */
  @Test
  internal fun executesCheckedInSamplesAgainstLocalPluginBuild() {
    val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "mise.toml").exists() }
    val basicDir = File(repoRoot, "samples/basic")
    val compositeDir = File(repoRoot, "samples/composite-build")

    val basicResult =
      GradleRunner.create()
        .withProjectDir(basicDir)
        .withArguments(":collectBuildReports", "-PuseLocalPlugin=true", "--stacktrace")
        .build()
    val basicOutcome = basicResult.task(":collectBuildReports")?.outcome
    assertTrue(basicOutcome == TaskOutcome.SUCCESS || basicOutcome == TaskOutcome.UP_TO_DATE, "Got $basicOutcome")

    val compositeResult =
      GradleRunner.create()
        .withProjectDir(compositeDir)
        .withArguments(":collectBuildReports", "-PuseLocalPlugin=true", "--stacktrace")
        .build()
    val compositeOutcome = compositeResult.task(":collectBuildReports")?.outcome
    assertTrue(
      compositeOutcome == TaskOutcome.SUCCESS || compositeOutcome == TaskOutcome.UP_TO_DATE,
      "Got $compositeOutcome",
    )

    val compositeJson = File(compositeDir, "build/reports/build-info/workspace-report.json").readText()
    val compositeReport = Json.decodeFromString<WorkspaceBuildReport>(compositeJson)
    val includedProject = compositeReport.projects.single { it.projectDir == "included-build" }
    assertEquals("included-build", includedProject.buildName)
    assertEquals(":included-build", includedProject.path)
    val index = BuildReportIndex(compositeReport)
    assertEquals(1, index.incomingDependenciesOf(includedProject).size)
  }

  private fun writeCcCompositeFixture(projectDir: File) {
    File(projectDir, "settings.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.settings")
      }
      rootProject.name = "cc-composite"
      includeBuild("included-lib")
      """.trimIndent(),
    )
    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.root")
      }
      tasks.register<Delete>("clean") {
        delete(layout.buildDirectory)
      }
      dependencies {
        buildReport("com.example:included-lib:1.0")
      }
      """.trimIndent(),
    )
    val includedDir = File(projectDir, "included-lib").apply { mkdirs() }
    File(includedDir, "settings.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.settings")
      }
      buildViewer {
        autoApply.set(true)
      }
      rootProject.name = "included-lib"
      """.trimIndent(),
    )
    File(includedDir, "build.gradle.kts").writeText(
      """
      group = "com.example"
      version = "1.0"
      """.trimIndent(),
    )
  }

  private fun writeIsolatedProjectFixture(projectDir: File) {
    File(projectDir, "settings.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.settings")
      }
      rootProject.name = "isolated-workspace"
      include(":app")
      """.trimIndent(),
    )

    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.root")
      }

      dependencies {
        buildReport(project(":app"))
      }
      """.trimIndent(),
    )

    val appDir = File(projectDir, "app").apply { mkdirs() }
    File(appDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.project")
      }
      group = "com.example"
      version = "1.2.3"
      """.trimIndent(),
    )
  }

  private fun writeCompositeMismatchFixture(projectDir: File) {
    File(projectDir, "settings.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.settings")
      }
      buildViewer {
        autoApply.set(true)
      }
      rootProject.name = "composite-mismatch"
      include(":app")
      includeBuild("included-build")
      """.trimIndent(),
    )
    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.root")
      }
      dependencies {
        buildReport(project(":app"))
        buildReport("dev.fnc314.samples:included-sample:1.0")
      }
      """.trimIndent(),
    )
    val appDir = File(projectDir, "app").apply { mkdirs() }
    File(appDir, "build.gradle.kts").writeText(
      """
      plugins {
        `java-library`
      }
      group = "dev.fnc314.samples"
      version = "1.0"
      dependencies {
        implementation("dev.fnc314.samples:included-sample:1.0")
      }
      """.trimIndent(),
    )
    val includedDir = File(projectDir, "included-build").apply { mkdirs() }
    File(includedDir, "settings.gradle.kts").writeText(
      """
      plugins {
        id("dev.fnc314.gradle.plugins.build-viewer.settings")
      }
      buildViewer {
        autoApply.set(true)
      }
      rootProject.name = "included-sample"
      """.trimIndent(),
    )
    File(includedDir, "build.gradle.kts").writeText(
      """
      plugins {
        `java-library`
      }
      group = "dev.fnc314.samples"
      version = "1.0"
      """.trimIndent(),
    )
  }
}
