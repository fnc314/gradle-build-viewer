package dev.fnc314.gradle.plugins.buildviewer.cli

import com.github.ajalt.clikt.testing.test
import dev.fnc314.gradle.plugins.buildviewer.project.startLoopbackReportServer
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * CLI option parsing and execution tests for [GradleBuildViewerCommand].
 */
internal class GradleBuildViewerCommandTest {
  /** Verifies `--file`, `--root`, `--project`, and `--summary` options render the scoped summary. */
  @Test
  internal fun runsSummaryFromLocalFileWithRootScope(@TempDir tempDir: File) {
    val reportFile = File(tempDir, "workspace-report.json")
    reportFile.writeText(
      """
      {
        "workspaceName": "cli-ws",
        "projectCount": 2,
        "includedBuilds": [{"name": "frontend", "dir": "frontend", "officialPath": ":frontend"}],
        "projects": [
          {"buildName": "frontend", "path": ":frontend:app", "localPath": ":app", "name": "app", "projectDir": "frontend/app"},
          {"buildName": "backend", "path": ":backend:api", "localPath": ":api", "name": "api", "projectDir": "backend/api"}
        ]
      }
      """.trimIndent(),
    )

    val result =
      GradleBuildViewerCommand().test(
        listOf("--file", reportFile.absolutePath, "--root", "frontend", "--project", "app", "--summary"),
      )
    assertEquals(0, result.statusCode, result.output)
    assertTrue(result.stdout.contains("Gradle Workspace: cli-ws"), result.stdout)
    assertTrue(result.stdout.contains("Projects: 1"), result.stdout)
    assertTrue(result.stdout.contains("frontend"), result.stdout)
  }

  /** Verifies `--url` and `--summary` fetch live JSON from [startLoopbackReportServer]. */
  @Test
  internal fun runsSummaryFromLoopbackUrl() {
    val payload =
      """{"workspaceName":"http-ws","projectCount":1,"projects":[{"buildName":"root","path":":","name":"http-ws"}]}"""
    val server = startLoopbackReportServer(payload.toByteArray(StandardCharsets.UTF_8), 0)
    try {
      val result =
        GradleBuildViewerCommand().test(
          listOf("--url", "http://127.0.0.1:${server.address.port}/api/build-report.json", "--summary"),
        )
      assertEquals(0, result.statusCode, result.output)
      assertTrue(result.stdout.contains("Gradle Workspace: http-ws"), result.stdout)
      assertTrue(result.stdout.contains("Included builds: 0 | Builds: 1 | Projects: 1"), result.stdout)
    } finally {
      server.stop(0)
    }
  }
}
