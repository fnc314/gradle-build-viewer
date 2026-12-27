package dev.fnc314.gradle.plugins.buildviewer.project

/**
 * Supplies the latest UTF-8 `workspace-report.json` bytes for each HTTP request.
 */
public fun interface ReportPayloadProvider {
  /**
   * Reads and returns the current report payload bytes.
   *
   * @return Raw UTF-8 JSON bytes.
   */
  public operator fun invoke(): ByteArray
}
