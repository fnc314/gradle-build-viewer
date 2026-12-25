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
}
