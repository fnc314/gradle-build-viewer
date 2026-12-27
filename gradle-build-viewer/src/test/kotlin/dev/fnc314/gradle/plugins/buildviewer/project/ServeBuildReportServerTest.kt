package dev.fnc314.gradle.plugins.buildviewer.project

import dev.fnc314.gradle.plugins.buildviewer.client.BuildReportClient
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Integration tests exercising [startLoopbackReportServer] live reload and HTTP method semantics.
 */
internal class ServeBuildReportServerTest {
  /** Verifies `/api/build-report.json` reflects live disk updates and enforces `GET`/`HEAD`/`405` semantics. */
  @Test
  internal fun servesLiveUpdatesAndEnforcesHttpMethods(@TempDir tempDir: File) {
    val reportFile = File(tempDir, "workspace-report.json")
    reportFile.writeText("""{"workspaceName":"ws-v1","projectCount":0,"projects":[]}""")

    val server = startLoopbackReportServer(ReportPayloadProvider { reportFile.readBytes() }, 0)
    val baseUrl = "http://127.0.0.1:${server.address.port}"
    val http = HttpClient.newHttpClient()
    val reportClient = BuildReportClient()
    try {
      val v1 = reportClient.fetchFromUrl("$baseUrl/api/build-report.json")
      assertEquals("ws-v1", v1.workspaceName)
      assertEquals(0, v1.projectCount)

      reportFile.writeText(
        """{"workspaceName":"ws-v2","projectCount":1,"projects":[{"buildName":"root","path":":","name":"ws-v2"}]}""",
      )
      val v2 = reportClient.fetchFromUrl("$baseUrl/api/build-report.json")
      assertEquals("ws-v2", v2.workspaceName)
      assertEquals(1, v2.projectCount)

      val health =
        http.send(
          HttpRequest.newBuilder(URI.create("$baseUrl/health")).GET().build(),
          HttpResponse.BodyHandlers.ofString(),
        )
      assertEquals(200, health.statusCode())
      assertEquals("ok", health.body())

      val root =
        http.send(
          HttpRequest.newBuilder(URI.create("$baseUrl/")).GET().build(),
          HttpResponse.BodyHandlers.ofString(),
        )
      assertEquals(200, root.statusCode())
      assertTrue(root.body().contains("/api/build-report.json"))

      val head =
        http.send(
          HttpRequest.newBuilder(URI.create("$baseUrl/api/build-report.json"))
            .method("HEAD", HttpRequest.BodyPublishers.noBody())
            .build(),
          HttpResponse.BodyHandlers.ofString(),
        )
      assertEquals(200, head.statusCode())
      assertEquals("", head.body())
      assertEquals("no-store", head.headers().firstValue("Cache-Control").orElse(""))

      val post =
        http.send(
          HttpRequest.newBuilder(URI.create("$baseUrl/api/build-report.json"))
            .POST(HttpRequest.BodyPublishers.ofString("{}"))
            .build(),
          HttpResponse.BodyHandlers.ofString(),
        )
      assertEquals(405, post.statusCode())
      assertEquals("GET, HEAD", post.headers().firstValue("Allow").orElse(""))
    } finally {
      server.stop(0)
    }
  }
}
