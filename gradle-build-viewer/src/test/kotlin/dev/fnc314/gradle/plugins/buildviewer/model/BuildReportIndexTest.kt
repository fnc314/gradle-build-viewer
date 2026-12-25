package dev.fnc314.gradle.plugins.buildviewer.model

import com.sun.net.httpserver.HttpServer
import dev.fnc314.gradle.plugins.buildviewer.client.BuildReportClient
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Unit tests for [BuildReportIndex] and [BuildReportClient].
 */
internal class BuildReportIndexTest {
  @Test
  internal fun computesIncomingDependenciesAndFiltersProjects() {
    val core =
      ProjectBuildReport(
        buildName = "frontend",
        path = ":core:data",
        name = "data",
        group = "dev.fnc314.sample.core.data",
        version = "2.0.0",
      )
    val app =
      ProjectBuildReport(
        buildName = "frontend",
        path = ":apps:android",
        name = "android",
        group = "dev.fnc314.sample.apps.android",
        version = "2.0.0",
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
    assertEquals(1, index.filterProjects("android").size)
    val rows = index.buildVisibleTree("", expandedIds = setOf("frontend", "frontend:apps"))
    assertEquals(4, rows.size)
  }

  @Test
  internal fun fetchesWorkspaceReportOverLoopbackHttp() {
    val json =
      """{"workspaceName":"sample-workspace","projectCount":1,""" +
        """"projects":[{"buildName":"root","path":":","name":"sample-workspace"}]}"""
    val bytes = json.toByteArray(StandardCharsets.UTF_8)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/api/build-report.json") { exchange ->
      exchange.sendResponseHeaders(200, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
    server.start()
    try {
      val report = BuildReportClient().fetchFromUrl("http://127.0.0.1:${server.address.port}/api/build-report.json")
      assertEquals("sample-workspace", report.workspaceName)
      assertEquals(1, report.projects.size)
    } finally {
      server.stop(0)
    }
  }
}
