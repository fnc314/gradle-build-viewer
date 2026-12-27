package dev.fnc314.gradle.plugins.buildviewer.model

import dev.fnc314.gradle.plugins.buildviewer.client.BuildReportClient
import dev.fnc314.gradle.plugins.buildviewer.project.ProjectBuildReportPlugin
import dev.fnc314.gradle.plugins.buildviewer.project.startLoopbackReportServer
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit tests for [BuildReportIndex], [BuildReportClient], and property filtering.
 */
internal class BuildReportIndexTest {
  /** Verifies intra-build incoming dependencies, filtering, and tree counts. */
  @Test
  internal fun computesIncomingDependenciesAndFiltersProjects() {
    val core =
      ProjectBuildReport(
        buildName = "frontend",
        path = ":core:data",
        name = "data",
        group = "dev.fnc314.sample.core.data",
        version = "2.0.0",
        projectDir = "frontend/core/data",
      )
    val app =
      ProjectBuildReport(
        buildName = "frontend",
        path = ":apps:android",
        name = "android",
        group = "dev.fnc314.sample.apps.android",
        version = "2.0.0",
        projectDir = "frontend/apps/android",
        dependencies = listOf(
          ReportedDependency(
            configuration = "implementation",
            kind = "project",
            target = ":core:data",
          ),
        ),
      )

    val index = BuildReportIndex(WorkspaceBuildReport("sample-workspace", 2, projects = listOf(core, app)))
    val incoming = index.incomingDependenciesOf(core)
    assertEquals(1, incoming.size)
    assertEquals(":frontend:apps:android", incoming.first().fromQualifiedId)
    assertFalse(incoming.first().isCompositeSubstitution)
    assertEquals(1, index.outgoingWorkspaceDependenciesOf(app).size)
    assertEquals(1, index.filterProjects("android").size)
    assertEquals(1, index.filterProjects("frontend/core").size)
    assertEquals(1, index.filterProjects("data").size)

    val rows = index.buildVisibleTree("", expandedIds = setOf("frontend", "frontend:apps"))
    assertEquals(4, rows.size)
    assertEquals(2, rows.first().descendantProjectCount)
  }

  /** Verifies cross-included-build GAV dependencies and `includedBuildOf` directory fallback. */
  @Test
  internal fun resolvesCrossBuildCompositeEdgesAndDirectoryFallback() {
    val includedBuild =
      IncludedBuildInfo(
        name = "included-build",
        dir = "tools/included-build",
        officialPath = ":included-build",
      )
    val lib =
      ProjectBuildReport(
        buildName = "included-sample",
        path = ":included-sample",
        localPath = ":",
        name = "included-sample",
        group = "dev.fnc314.samples",
        version = "1.0",
        projectDir = "tools/included-build",
      )
    val app =
      ProjectBuildReport(
        buildName = "root-ws",
        path = ":app",
        localPath = ":app",
        name = "app",
        group = "dev.fnc314.samples",
        version = "1.0",
        projectDir = "app",
        dependencies = listOf(
          ReportedDependency(
            configuration = "implementation",
            kind = "external",
            group = "dev.fnc314.samples",
            name = "included-sample",
            version = "1.0",
            target = "dev.fnc314.samples:included-sample",
          ),
        ),
      )

    val index =
      BuildReportIndex(
        WorkspaceBuildReport(
          workspaceName = "ws",
          projectCount = 2,
          includedBuilds = listOf(includedBuild),
          projects = listOf(lib, app),
        ),
      )
    assertEquals(includedBuild, index.includedBuildOf(lib))
    val incoming = index.incomingDependenciesOf(lib)
    assertEquals(1, incoming.size)
    assertEquals(":root-ws:app", incoming.single().fromQualifiedId)
    assertTrue(incoming.single().isCompositeSubstitution)
    val outgoing = index.outgoingWorkspaceDependenciesOf(app)
    assertEquals(1, outgoing.size)
    assertEquals(":included-sample", outgoing.single().targetQualifiedId)
    assertTrue(outgoing.single().isCompositeSubstitution)
  }

  /** Verifies multiline rejection before truncation and core property retention within the 40-property budget. */
  @Test
  internal fun filtersMultilineValuesBeforeTruncationAndRetainsCoreProperties() {
    val raw =
      buildMap {
        put("name", "demo")
        put("group", "com.example")
        put("version", "1.0.0")
        put("path", ":demo")
        put("description", "Demo module")
        put("defaultTasks", "[]")
        put("status", "integration")
        put("org.gradle.long-multiline", "a".repeat(200) + "\nSECRET_LINE")
        put("org.gradle.cr-value", "prefix\rsuffix")
        put("org.gradle.apiKey", "filtered")
        repeat(45) { idx ->
          put("android.prop.$idx", "val-$idx")
        }
      }

    val filtered = ProjectBuildReportPlugin.filterSafeProperties(raw)
    assertEquals(40, filtered.size)
    assertEquals("demo", filtered["name"])
    assertEquals("com.example", filtered["group"])
    assertEquals("1.0.0", filtered["version"])
    assertEquals("Demo module", filtered["description"])
    assertTrue("org.gradle.long-multiline" !in filtered)
    assertTrue("org.gradle.cr-value" !in filtered)
    assertTrue("org.gradle.apiKey" !in filtered)
  }

  /** Verifies [BuildReportClient] fetches reports from [startLoopbackReportServer]. */
  @Test
  internal fun fetchesWorkspaceReportOverLoopbackHttp() {
    val json =
      """{"workspaceName":"sample-workspace","projectCount":1,""" +
        """"projects":[{"buildName":"root","path":":","name":"sample-workspace"}]}"""
    val server = startLoopbackReportServer(json.toByteArray(StandardCharsets.UTF_8), 0)
    try {
      val report = BuildReportClient().fetchFromUrl("http://127.0.0.1:${server.address.port}/api/build-report.json")
      assertEquals("sample-workspace", report.workspaceName)
      assertEquals(1, report.projects.size)
    } finally {
      server.stop(0)
    }
  }
}
