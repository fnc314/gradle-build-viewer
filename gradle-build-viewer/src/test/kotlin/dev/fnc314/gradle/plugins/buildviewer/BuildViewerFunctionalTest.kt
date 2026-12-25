package dev.fnc314.gradle.plugins.buildviewer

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
  @Test
  fun collectsProjectReportIntoWorkspaceReport(@TempDir projectDir: File) {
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
    assertEquals("com.example", report.projects.single().group)
    assertEquals("1.2.3", report.projects.single().version)
  }

  @Test
  fun supportsConfigurationCacheAndIsolatedProjects(@TempDir projectDir: File) {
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

  @Test
  fun viewBuildReportPrintsSummaryInNonInteractiveMode() {
    val projectDir = java.nio.file.Files.createTempDirectory("gbv-view-summary-test").toFile()
    writeIsolatedProjectFixture(projectDir)

    val result =
      GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(":viewBuildReport", "-PbuildReportSummary=true", "--stacktrace")
        .build()

    assertEquals(TaskOutcome.SUCCESS, result.task(":viewBuildReport")?.outcome)
    assertTrue(result.output.contains("Gradle Workspace: isolated-workspace"), result.output)
    assertTrue(result.output.contains("Projects: 1"), result.output)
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
}
