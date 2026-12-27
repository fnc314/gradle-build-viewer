package dev.fnc314.gradle.plugins.buildviewer.project

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Starts a loopback-only HTTP server serving fresh bytes from [payloadProvider] at
 * `/api/build-report.json`, discovery JSON at `/`, and `"ok"` at `/health`.
 *
 * @param payloadProvider Provider invoked on each request to fetch the latest report bytes.
 * @param port Loopback TCP port (`0` chooses an ephemeral port).
 * @return Started [HttpServer] bound to `127.0.0.1`.
 */
internal fun startLoopbackReportServer(payloadProvider: ReportPayloadProvider, port: Int): HttpServer {
  val server = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0)
  val executor: ExecutorService =
    Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "gbv-loopback-http").apply { isDaemon = true }
    }
  server.executor = executor

  server.createContext("/api/build-report.json") { exchange ->
    handleGetOrHead(exchange, JSON_CONTENT_TYPE, cacheControl = "no-store", bodyProvider = payloadProvider)
  }
  server.createContext("/health") { exchange ->
    handleGetOrHead(exchange, TEXT_CONTENT_TYPE, cacheControl = null) { HEALTH_BODY }
  }
  server.createContext("/") { exchange ->
    if (exchange.requestURI.path == "/") {
      handleGetOrHead(exchange, JSON_CONTENT_TYPE, cacheControl = null) { DISCOVERY_BODY }
    } else {
      sendEmptyStatus(exchange, HTTP_NOT_FOUND)
    }
  }
  server.start()
  return server
}

/**
 * Starts a loopback-only HTTP server serving static [payload] bytes at `/api/build-report.json`.
 *
 * @param payload Static UTF-8 JSON payload bytes.
 * @param port Loopback TCP port (`0` chooses an ephemeral port).
 * @return Started [HttpServer] bound to `127.0.0.1`.
 */
internal fun startLoopbackReportServer(payload: ByteArray, port: Int): HttpServer =
  startLoopbackReportServer(ReportPayloadProvider { payload }, port)

private fun handleGetOrHead(
  exchange: HttpExchange,
  contentType: String,
  cacheControl: String?,
  bodyProvider: ReportPayloadProvider,
) {
  val method = exchange.requestMethod
  if (method != "GET" && method != "HEAD") {
    exchange.responseHeaders.add("Allow", "GET, HEAD")
    sendEmptyStatus(exchange, HTTP_METHOD_NOT_ALLOWED)
    return
  }
  val body = bodyProvider()
  exchange.responseHeaders.add("Content-Type", contentType)
  if (cacheControl != null) {
    exchange.responseHeaders.add("Cache-Control", cacheControl)
  }
  if (method == "HEAD") {
    exchange.responseHeaders.add("Content-Length", body.size.toString())
    exchange.sendResponseHeaders(HTTP_OK, NO_RESPONSE_BODY)
    exchange.close()
  } else {
    exchange.sendResponseHeaders(HTTP_OK, body.size.toLong())
    exchange.responseBody.use { it.write(body) }
  }
}

private fun sendEmptyStatus(exchange: HttpExchange, statusCode: Int) {
  exchange.sendResponseHeaders(statusCode, NO_RESPONSE_BODY)
  exchange.close()
}

private const val HTTP_OK: Int = 200
private const val HTTP_NOT_FOUND: Int = 404
private const val HTTP_METHOD_NOT_ALLOWED: Int = 405
private const val NO_RESPONSE_BODY: Long = -1L
private const val JSON_CONTENT_TYPE: String = "application/json; charset=utf-8"
private const val TEXT_CONTENT_TYPE: String = "text/plain; charset=utf-8"
private val HEALTH_BODY: ByteArray = "ok".toByteArray(StandardCharsets.UTF_8)
private val DISCOVERY_BODY: ByteArray =
  """{"status":"ok","endpoints":["/api/build-report.json","/health"]}""".toByteArray(StandardCharsets.UTF_8)
