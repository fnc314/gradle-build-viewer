package dev.fnc314.gradle.plugins.buildviewer.ui

import com.github.ajalt.mordant.rendering.TextColors.brightBlue
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.terminal.Terminal
import dev.fnc314.gradle.plugins.buildviewer.model.BuildReportIndex
import dev.fnc314.gradle.plugins.buildviewer.model.TreeRow

/**
 * Available analytical inspector tabs in the right-hand pane.
 *
 * @property label Short display label shown in the tab header.
 */
public enum class InspectorTab(public val label: String) {
  /** Project coordinates, version, directory, and properties. */
  OVERVIEW("1:Overview"),

  /** Outgoing (`->`) and incoming (`<-`) project, composite, & external dependencies. */
  DEPENDENCIES("2:Deps"),

  /** Applied Gradle plugin IDs and plugin classes. */
  PLUGINS("3:Plugins"),

  /** Configured Gradle extensions. */
  EXTENSIONS("4:Extensions"),

  /** Registered Gradle tasks grouped by task group. */
  TASKS("5:Tasks"),

  /** ASCII intra-build and composite dependency & reverse-impact tree. */
  GRAPH("6:Graph"),
}

/**
 * Mutable internal state backing an interactive [BuildViewerApp] session.
 *
 * @property index Current indexed workspace build report.
 * @property filter Committed project search filter query.
 * @property filterDraft Uncommitted filter text during inline `/` editing.
 * @property filterEditing Whether inline `/` filter editing is active.
 * @property selectedIdx Currently selected row index inside the visible tree.
 * @property inspectorScroll Vertical scroll offset for the right-hand inspector pane.
 * @property activeTab Active inspector tab.
 * @property expandedIds Set of currently expanded tree folder node IDs.
 * @property statusMessage Optional transient footer status or error message.
 * @property running Whether the event loop should continue running.
 * @property cachedRows Memoized visible tree rows.
 * @property cachedMatchedCount Memoized count of projects matching [activeFilter].
 * @property cacheVersion Version corresponding to [cachedRows].
 * @property stateVersion Monotonically incremented version bumped when tree inputs change.
 */
private class ViewerState(
  internal var index: BuildReportIndex,
  internal var filter: String = "",
  internal var filterDraft: String = "",
  internal var filterEditing: Boolean = false,
  internal var selectedIdx: Int = 0,
  internal var inspectorScroll: Int = 0,
  internal var activeTab: InspectorTab = InspectorTab.OVERVIEW,
  internal val expandedIds: MutableSet<String> = mutableSetOf(),
  internal var statusMessage: String? = null,
  internal var running: Boolean = true,
  internal var cachedRows: List<TreeRow> = emptyList(),
  internal var cachedMatchedCount: Int = 0,
  internal var cacheVersion: Int = -1,
  internal var stateVersion: Int = 0,
) {
  /** Active query displayed in the tree (live draft while editing). */
  internal val activeFilter: String
    get() = if (filterEditing) filterDraft else filter

  /** Marks cached tree rows dirty so the next frame recomputes visible rows. */
  internal fun invalidateTree() {
    stateVersion += 1
  }

  /** Returns memoized visible rows and matched project count, rebuilding only when inputs change. */
  internal fun ensureRows(): List<TreeRow> {
    if (cacheVersion != stateVersion) {
      val query = activeFilter
      cachedMatchedCount = index.filterProjects(query).size
      cachedRows = index.buildVisibleTree(query, expandedIds)
      cacheVersion = stateVersion
    }
    return cachedRows
  }
}

/**
 * Interactive Vim-like terminal viewer for a [BuildReportIndex].
 *
 * Renders a full-screen Mordant split-pane layout (`Panel` + `table`) inside the
 * terminal alternate screen buffer with `↑/↓`/`j/k` navigation, `[/]`/`PgUp`/`PgDn`
 * right-pane scrolling, `←/→`/`1`-`6`/`Tab`/`Shift+Tab` tabs, inline `/` search filtering,
 * resilient `r` reload, and `q`/`Esc` to quit.
 *
 * @property terminal Mordant [Terminal] used for rendering and summary output.
 * @property reloader Callback invoked when pressing `r` to reload the report index.
 */
public class BuildViewerApp(
  private val terminal: Terminal = Terminal(),
  private val reloader: () -> BuildReportIndex,
) {
  private var ttyPath: String? = null

  /**
   * Configures an explicit POSIX TTY device path for interactive sessions.
   *
   * @param path Explicit TTY path (e.g. from `-PbuildReportTty`), or `null` for automatic detection.
   * @return This [BuildViewerApp] instance.
   */
  internal fun withTtyPath(path: String?): BuildViewerApp = apply {
    ttyPath = path
  }

  /**
   * Prints a concise non-interactive summary of [index] to [terminal].
   *
   * @param index Indexed workspace build report.
   */
  public fun printSummary(index: BuildReportIndex) {
    terminal.println(bold(brightBlue("Gradle Workspace: ${index.report.workspaceName}")))
    terminal.println(
      "Included builds: ${index.report.includedBuilds.size} | " +
        "Builds: ${index.projectsByBuild.size} | Projects: ${index.allProjects.size}",
    )
    for ((buildName, projects) in index.projectsByBuild) {
      val taskCount = projects.sumOf { it.tasks.size }
      val depCount = projects.sumOf { it.dependencies.size }
      terminal.println("  ${cyan(buildName)} — ${projects.size} projects, $depCount deps, $taskCount tasks")
    }
  }

  /**
   * Launches the interactive Vim-like terminal loop in the alternate screen buffer.
   * Falls back cleanly to [printSummary] when no interactive TTY is attached.
   *
   * @param initialIndex Initial [BuildReportIndex].
   * @param initialFilter Optional initial project filter.
   */
  public fun runInteractive(initialIndex: BuildReportIndex, initialFilter: String = "") {
    val session = openInteractiveTerminalSession(terminal, ttyPath)
    if (session == null) {
      printSummary(initialIndex)
      terminal.println(
        "Interactive TUI requires an attached terminal " +
          "(run with '--no-daemon --console=plain' or 'java -jar gradle-build-viewer-<version>-cli.jar').",
      )
      return
    }
    session.use { activeSession ->
      runWithSession(activeSession, initialIndex, initialFilter)
    }
  }

  /**
   * Runs the interactive event loop against an explicit [TerminalIoSession].
   *
   * @param session Active terminal I/O session.
   * @param initialIndex Initial [BuildReportIndex].
   * @param initialFilter Optional initial project filter.
   */
  internal fun runWithSession(
    session: TerminalIoSession,
    initialIndex: BuildReportIndex,
    initialFilter: String = "",
  ) {
    val state = ViewerState(index = initialIndex, filter = initialFilter)
    while (state.running) {
      val rows = state.ensureRows()
      state.selectedIdx = if (rows.isNotEmpty()) state.selectedIdx.coerceIn(0, rows.lastIndex) else 0
      val width = session.width
      val height = session.height
      val maxScroll =
        BuildViewerRenderer.maxInspectorScroll(
          state.index,
          rows.getOrNull(state.selectedIdx),
          state.activeTab,
          height,
          width,
        )
      state.inspectorScroll = state.inspectorScroll.coerceIn(0, maxScroll)

      val snapshot =
        ViewerRenderSnapshot(
          index = state.index,
          rows = rows,
          matchedProjectCount = state.cachedMatchedCount,
          selectedIdx = state.selectedIdx,
          activeTab = state.activeTab,
          filter = state.activeFilter,
          filterEditing = state.filterEditing,
          inspectorScroll = state.inspectorScroll,
          statusMessage = state.statusMessage,
          width = width,
          height = height,
        )
      session.writeFrame(terminal.render(BuildViewerRenderer.buildLayout(snapshot)))
      val key = session.readKey(state.filterEditing)
      if (key == ViewerKey.Eof) break
      handleKey(key, state, rows, maxScroll)
    }
  }

  private fun handleKey(
    key: ViewerKey,
    state: ViewerState,
    rows: List<TreeRow>,
    maxScroll: Int,
  ) {
    if (state.filterEditing) {
      handleFilterKey(key, state)
      return
    }
    state.statusMessage = null
    val tabCount = InspectorTab.entries.size
    when (key) {
      ViewerKey.Quit, ViewerKey.Escape -> state.running = false
      ViewerKey.MoveDown -> moveSelection(state, rows.lastIndex, delta = 1)
      ViewerKey.MoveUp -> moveSelection(state, rows.lastIndex, delta = -1)
      ViewerKey.ExpandOrEnter -> expandNode(rows.getOrNull(state.selectedIdx), state, rows.lastIndex)
      ViewerKey.Collapse -> collapseNode(rows.getOrNull(state.selectedIdx), rows, state)
      ViewerKey.JumpTop -> setSelection(state, 0)
      ViewerKey.JumpBottom -> if (rows.isNotEmpty()) setSelection(state, rows.lastIndex)
      ViewerKey.NextTab -> switchTab(state, (state.activeTab.ordinal + 1) % tabCount)
      ViewerKey.PrevTab -> switchTab(state, (state.activeTab.ordinal - 1 + tabCount) % tabCount)
      is ViewerKey.SelectTab -> switchTab(state, key.tab.ordinal)
      ViewerKey.ScrollInspectorDown -> scrollInspector(state, SCROLL_STEP, maxScroll)
      ViewerKey.ScrollInspectorUp -> scrollInspector(state, -SCROLL_STEP, maxScroll)
      ViewerKey.StartFilter -> beginFilterEdit(state)
      ViewerKey.Reload -> reloadReport(state)
      else -> Unit
    }
  }

  private fun scrollInspector(
    state: ViewerState,
    delta: Int,
    maxScroll: Int,
  ) {
    state.inspectorScroll = (state.inspectorScroll + delta).coerceIn(0, maxScroll)
  }

  private fun handleFilterKey(key: ViewerKey, state: ViewerState) {
    when (key) {
      ViewerKey.Escape -> {
        state.filterEditing = false
        state.filterDraft = state.filter
        state.selectedIdx = 0
        state.inspectorScroll = 0
        state.invalidateTree()
      }

      ViewerKey.ExpandOrEnter -> {
        state.filter = state.filterDraft.trim()
        state.filterEditing = false
        state.selectedIdx = 0
        state.inspectorScroll = 0
        state.invalidateTree()
      }

      ViewerKey.Backspace -> {
        if (state.filterDraft.isNotEmpty()) {
          state.filterDraft = state.filterDraft.dropLast(1)
          state.selectedIdx = 0
          state.inspectorScroll = 0
          state.invalidateTree()
        }
      }

      is ViewerKey.TextChar -> {
        state.filterDraft += key.ch
        state.selectedIdx = 0
        state.inspectorScroll = 0
        state.invalidateTree()
      }

      ViewerKey.Quit -> {
        state.running = false
      }

      else -> {
        // Ignore navigation/special keys while editing inline filter text.
      }
    }
  }

  private fun beginFilterEdit(state: ViewerState) {
    state.filterEditing = true
    state.filterDraft = state.filter
    state.invalidateTree()
  }

  private fun reloadReport(state: ViewerState) {
    val result = runCatching { reloader() }
    val freshIndex = result.getOrNull()
    if (freshIndex != null) {
      state.index = freshIndex
      state.inspectorScroll = 0
      state.statusMessage = "Reloaded workspace report"
      state.invalidateTree()
    } else {
      val err = result.exceptionOrNull()
      state.statusMessage = "Reload failed: ${err?.message ?: err?.javaClass?.simpleName ?: "Unknown error"}"
    }
  }

  private fun moveSelection(
    state: ViewerState,
    lastIndex: Int,
    delta: Int,
  ) {
    if (lastIndex < 0) return
    setSelection(state, (state.selectedIdx + delta).coerceIn(0, lastIndex))
  }

  private fun setSelection(state: ViewerState, targetIdx: Int) {
    if (targetIdx != state.selectedIdx) {
      state.selectedIdx = targetIdx
      state.inspectorScroll = 0
    }
  }

  private fun switchTab(state: ViewerState, ordinal: Int) {
    val target = InspectorTab.entries[ordinal]
    if (target != state.activeTab) {
      state.activeTab = target
      state.inspectorScroll = 0
    }
  }

  private fun expandNode(
    row: TreeRow?,
    state: ViewerState,
    lastIndex: Int,
  ) {
    if (row == null || !row.hasChildren) return
    if (!row.isExpanded) {
      state.expandedIds += row.id
      state.invalidateTree()
    } else if (state.selectedIdx < lastIndex) {
      setSelection(state, state.selectedIdx + 1)
    }
  }

  private fun collapseNode(
    row: TreeRow?,
    rows: List<TreeRow>,
    state: ViewerState,
  ) {
    if (row == null) return
    if (row.hasChildren && row.isExpanded) {
      state.expandedIds -= row.id
      state.invalidateTree()
    } else if (row.parentId != null) {
      val parentIdx = rows.indexOfFirst { it.id == row.parentId }
      if (parentIdx >= 0) setSelection(state, parentIdx)
    }
  }

  private companion object {
    private const val SCROLL_STEP: Int = 5
  }
}
