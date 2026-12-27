package dev.fnc314.gradle.plugins.buildviewer.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Round-trip serialization tests for [WorkspaceBuildReport] and [IncludedBuildInfo].
 */
internal class BuildViewerModelsTest {
  /** Verifies workspace reports with included builds serialize and deserialize identically. */
  @Test
  internal fun serializesAndDeserializesWorkspaceReportWithIncludedBuilds() {
    val includedBuild =
      IncludedBuildInfo(
        name = "plugins-projects",
        dir = "gradle/tools/plugins-projects",
        officialPath = ":plugins-projects",
      )
    val projectReport =
      ProjectBuildReport(
        buildName = "plugins-projects",
        path = ":plugins-projects",
        localPath = ":",
        name = "plugins-projects",
        group = "dev.fnc314.gradle.plugins",
        version = "1.0.0",
        projectDir = "gradle/tools/plugins-projects",
      )
    val report =
      WorkspaceBuildReport(
        workspaceName = "sample-workspace",
        projectCount = 1,
        includedBuilds = listOf(includedBuild),
        projects = listOf(projectReport),
      )

    val encoded = Json.encodeToString(report)
    val decoded = Json.decodeFromString<WorkspaceBuildReport>(encoded)
    assertEquals(report, decoded)
  }
}
