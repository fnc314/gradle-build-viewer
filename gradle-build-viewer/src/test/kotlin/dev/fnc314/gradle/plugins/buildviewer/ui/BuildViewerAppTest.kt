package dev.fnc314.gradle.plugins.buildviewer.ui

import com.github.ajalt.mordant.rendering.AnsiLevel
import com.github.ajalt.mordant.terminal.Terminal
import dev.fnc314.gradle.plugins.buildviewer.model.BuildReportIndex
import dev.fnc314.gradle.plugins.buildviewer.model.ProjectBuildReport
import dev.fnc314.gradle.plugins.buildviewer.model.ReportedTask
import dev.fnc314.gradle.plugins.buildviewer.model.WorkspaceBuildReport
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Headless interactive event-loop tests for [BuildViewerApp] using a scripted [TerminalIoSession].
 */
internal class BuildViewerAppTest {
  private val plainTerminal: Terminal = Terminal(ansiLevel = AnsiLevel.NONE, width = 120, height = 22)

  /** Verifies bare `Esc` quits cleanly while unmapped sequences (`ViewerKey.Ignored`) do not quit. */
  @Test
  internal fun escapeQuitsAndIgnoredKeyDoesNotQuit() {
    val session = ScriptedTerminalSession(listOf(ViewerKey.Ignored, ViewerKey.Escape))
    val app = BuildViewerApp(terminal = plainTerminal, reloader = { sampleIndex() })
    app.runWithSession(session, sampleIndex())
    assertEquals(2, session.frames.size)
  }

  /** Verifies inline `/` filter edits live, `Enter` applies, and `Esc` cancels restoring previous filter. */
  @Test
  internal fun inlineFilterAppliesAndCancelsCleanly() {
    val keys =
      listOf(
        ViewerKey.StartFilter,
        ViewerKey.TextChar('a'),
        ViewerKey.TextChar('p'),
        ViewerKey.TextChar('p'),
        ViewerKey.ExpandOrEnter,
        ViewerKey.StartFilter,
        ViewerKey.TextChar('z'),
        ViewerKey.Escape,
        ViewerKey.Quit,
      )
    val session = ScriptedTerminalSession(keys)
    val app = BuildViewerApp(terminal = plainTerminal, reloader = { sampleIndex() })
    app.runWithSession(session, sampleIndex())

    val appliedFrame = session.frames[5]
    assertTrue(appliedFrame.contains("[/app]"), appliedFrame)
    assertTrue(appliedFrame.contains("1/2 projects"), appliedFrame)

    val cancelledFrame = session.frames.last()
    assertTrue(cancelledFrame.contains("[/app]"), cancelledFrame)
    assertFalse(cancelledFrame.contains("[/appz]"), cancelledFrame)
  }

  /** Verifies right-pane scrolling advances lines and resets when switching tabs. */
  @Test
  internal fun scrollsInspectorAndResetsOnTabChange() {
    val keys =
      listOf(
        ViewerKey.ExpandOrEnter,
        ViewerKey.MoveDown,
        ViewerKey.SelectTab(InspectorTab.TASKS),
        ViewerKey.ScrollInspectorDown,
        ViewerKey.SelectTab(InspectorTab.OVERVIEW),
        ViewerKey.SelectTab(InspectorTab.TASKS),
        ViewerKey.Quit,
      )
    val session = ScriptedTerminalSession(keys)
    val app = BuildViewerApp(terminal = plainTerminal, reloader = { sampleIndex() })
    app.runWithSession(session, sampleIndex())

    val scrolledFrame = session.frames[4]
    assertTrue(scrolledFrame.contains("Lines 6–"), scrolledFrame)

    val resetFrame = session.frames[6]
    assertTrue(resetFrame.contains("Lines 1–"), resetFrame)
  }

  /** Verifies pressing `r` catches reload failures, keeps current index, and shows an error banner. */
  @Test
  internal fun reloadFailureShowsErrorBannerWithoutCrashing() {
    val session = ScriptedTerminalSession(listOf(ViewerKey.Reload, ViewerKey.Quit))
    val app =
      BuildViewerApp(
        terminal = plainTerminal,
        reloader = { throw IOException("Connection refused") },
      )
    app.runWithSession(session, sampleIndex())

    val errorFrame = session.frames.last()
    assertTrue(errorFrame.contains("Reload failed: Connection refused"), errorFrame)
    assertTrue(errorFrame.contains("sample-ws"), errorFrame)
  }

  private fun sampleIndex(): BuildReportIndex {
    val tasks = (1..40).map { idx -> ReportedTask(name = "task$idx", group = "build", description = "Desc $idx") }
    val app = ProjectBuildReport(buildName = "root", path = ":app", name = "app", tasks = tasks)
    val core = ProjectBuildReport(buildName = "root", path = ":core", name = "core")
    return BuildReportIndex(WorkspaceBuildReport("sample-ws", 2, projects = listOf(app, core)))
  }
}

private class ScriptedTerminalSession(private val keys: List<ViewerKey>) : TerminalIoSession {
  private var cursor: Int = 0

  /** Rendered ANSI/plain frames captured during the scripted session. */
  internal val frames: MutableList<String> = mutableListOf()

  override val width: Int = 120
  override val height: Int = 22

  override fun readKey(filterMode: Boolean): ViewerKey {
    val next = keys.getOrNull(cursor) ?: return ViewerKey.Eof
    cursor += 1
    return next
  }

  override fun writeFrame(ansiFrame: String) {
    frames += ansiFrame
  }

  override fun close() {
    // No-op for scripted test session
  }
}
