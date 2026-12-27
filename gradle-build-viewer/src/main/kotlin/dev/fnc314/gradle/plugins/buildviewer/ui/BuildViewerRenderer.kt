package dev.fnc314.gradle.plugins.buildviewer.ui

import com.github.ajalt.mordant.rendering.BorderType
import com.github.ajalt.mordant.rendering.OverflowWrap
import com.github.ajalt.mordant.rendering.TextColors.brightBlue
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.magenta
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.Widget
import com.github.ajalt.mordant.table.Borders
import com.github.ajalt.mordant.table.ColumnWidth
import com.github.ajalt.mordant.table.table
import com.github.ajalt.mordant.table.verticalLayout
import com.github.ajalt.mordant.widgets.Panel
import com.github.ajalt.mordant.widgets.Text
import dev.fnc314.gradle.plugins.buildviewer.model.BuildReportIndex
import dev.fnc314.gradle.plugins.buildviewer.model.ProjectBuildReport
import dev.fnc314.gradle.plugins.buildviewer.model.TreeRow
import java.util.Locale

/**
 * Snapshot of UI state required to render one split-pane terminal frame.
 *
 * @property index Indexed workspace build report.
 * @property rows Visible flattened tree rows.
 * @property matchedProjectCount Number of Gradle projects matching [filter].
 * @property selectedIdx Currently highlighted row index inside [rows].
 * @property activeTab Active right-pane [InspectorTab].
 * @property filter Active project search filter text.
 * @property filterEditing Whether inline `/` filter editing mode is currently active.
 * @property inspectorScroll Vertical scroll offset in the right-hand inspector pane.
 * @property statusMessage Optional transient status or error banner shown in the footer.
 * @property width Terminal width in columns.
 * @property height Terminal height in rows.
 */
internal data class ViewerRenderSnapshot(
  internal val index: BuildReportIndex,
  internal val rows: List<TreeRow>,
  internal val matchedProjectCount: Int,
  internal val selectedIdx: Int,
  internal val activeTab: InspectorTab,
  internal val filter: String,
  internal val filterEditing: Boolean = false,
  internal val inspectorScroll: Int = 0,
  internal val statusMessage: String? = null,
  internal val width: Int = 100,
  internal val height: Int = 28,
)

/**
 * Builds the full-screen Mordant [Widget] tree for the split-pane Gradle Build Viewer TUI.
 */
internal object BuildViewerRenderer {
  /**
   * Constructs the complete split-pane TUI [Widget] described by [snapshot].
   *
   * @param snapshot Current viewer render snapshot.
   * @return Composite Mordant [Widget] ready for single-frame rendering.
   */
  internal fun buildLayout(snapshot: ViewerRenderSnapshot): Widget {
    val bodyRows = (snapshot.height - CHROME_ROWS).coerceAtLeast(MIN_BODY_ROWS)
    val leftWidth = (snapshot.width * LEFT_PANE_PERCENT / PERCENT_DIVISOR).coerceIn(MIN_LEFT_WIDTH, MAX_LEFT_WIDTH)
    val rightWidth = (snapshot.width - leftWidth - BORDER_PADDING).coerceAtLeast(MIN_RIGHT_WIDTH)
    val selectedRow = snapshot.rows.getOrNull(snapshot.selectedIdx)
    val selectedProject = selectedRow?.project
    val explorerCount = if (snapshot.rows.isEmpty()) "0/0" else "${snapshot.selectedIdx + 1}/${snapshot.rows.size}"

    return verticalLayout {
      cell(buildHeader(snapshot))
      cell(
        table {
          borderType = BorderType.ROUNDED
          borderStyle = gray
          tableBorders = Borders.ALL
          column(0) { this.width = ColumnWidth.Fixed(leftWidth) }
          column(1) { this.width = ColumnWidth.Fixed(rightWidth) }
          header {
            val rightTitle =
              selectedProject?.let { "${it.qualifiedId} — ${snapshot.activeTab.label}" }
                ?: selectedRow?.let { "${it.id} (${it.descendantProjectCount} projects)" }
                ?: snapshot.activeTab.label
            row(
              bold(cyan("Explorer ($explorerCount)")),
              bold(magenta(rightTitle)),
            )
          }
          body {
            row(
              buildTreeList(snapshot.rows, snapshot.selectedIdx, bodyRows, leftWidth - CELL_PADDING),
              buildInspectorPane(
                index = snapshot.index,
                row = selectedRow,
                tab = snapshot.activeTab,
                scrollOffset = snapshot.inspectorScroll,
                maxRows = bodyRows,
                maxChars = rightWidth - CELL_PADDING,
              ),
            )
          }
        },
      )
      cell(buildFooter(snapshot.statusMessage))
    }
  }

  /**
   * Computes the maximum valid right-pane scroll offset for the given render parameters.
   *
   * @param index Indexed workspace build report.
   * @param row Currently selected tree row, or `null`.
   * @param tab Active inspector tab.
   * @param height Terminal height in rows.
   * @param width Terminal width in columns.
   * @return Non-negative maximum scroll offset.
   */
  internal fun maxInspectorScroll(
    index: BuildReportIndex,
    row: TreeRow?,
    tab: InspectorTab,
    height: Int,
    width: Int,
  ): Int {
    val project = row?.project ?: return 0
    val bodyRows = (height - CHROME_ROWS).coerceAtLeast(MIN_BODY_ROWS)
    val leftWidth = (width * LEFT_PANE_PERCENT / PERCENT_DIVISOR).coerceIn(MIN_LEFT_WIDTH, MAX_LEFT_WIDTH)
    val rightWidth = (width - leftWidth - BORDER_PADDING).coerceAtLeast(MIN_RIGHT_WIDTH)
    val lines = buildInspectorLines(index, project, tab, rightWidth - CELL_PADDING)
    val visibleContentRows = (bodyRows - 1).coerceAtLeast(1)
    return if (lines.size > bodyRows) (lines.size - visibleContentRows).coerceAtLeast(0) else 0
  }

  private fun buildHeader(snapshot: ViewerRenderSnapshot): Widget {
    val title = bold(brightBlue("Gradle Build Viewer — ${snapshot.index.report.workspaceName}"))
    val includedCount = snapshot.index.report.includedBuilds.size
    val totalProjects = snapshot.index.allProjects.size
    val counts = gray(" ($includedCount included · ${snapshot.matchedProjectCount}/$totalProjects projects)")
    val filterBadge =
      when {
        snapshot.filterEditing -> "  " + yellow("[/${snapshot.filter}▌ (Enter apply · Esc cancel)]")
        snapshot.filter.isNotEmpty() -> "  " + yellow("[/${snapshot.filter}]")
        else -> ""
      }
    val tabs =
      InspectorTab.entries.joinToString("  ") { tab ->
        if (tab == snapshot.activeTab) bold(cyan("[${tab.label}]")) else gray(tab.label)
      }
    val headerBody =
      verticalLayout {
        cell(Text(title + counts + filterBadge, overflowWrap = OverflowWrap.ELLIPSES))
        cell(Text(tabs, overflowWrap = OverflowWrap.ELLIPSES))
      }
    return Panel(
      content = headerBody,
      borderType = BorderType.ROUNDED,
      borderStyle = brightBlue,
      expand = true,
    )
  }

  private fun buildFooter(statusMessage: String?): Widget {
    val text =
      if (!statusMessage.isNullOrBlank()) {
        yellow(" $statusMessage")
      } else {
        gray(
          " ↑/↓ j/k: move   →/l: expand   ←/h: collapse   [/]: scroll   1-6/Tab: tabs   /: filter   r: reload   q/Esc: quit",
        )
      }
    return Text(text, overflowWrap = OverflowWrap.ELLIPSES)
  }

  private fun buildTreeList(
    rows: List<TreeRow>,
    selectedIdx: Int,
    maxRows: Int,
    maxChars: Int,
  ): Widget {
    if (rows.isEmpty()) {
      return Text(yellow("No matching projects."))
    }
    val start = (selectedIdx - maxRows / 2).coerceAtLeast(0)
    val end = (start + maxRows).coerceAtMost(rows.size)
    val lines =
      (start until end).map { i ->
        val row = rows[i]
        val indent = "  ".repeat(row.depth)
        val glyph =
          when {
            row.hasChildren && row.isExpanded -> "▾ "
            row.hasChildren -> "▸ "
            else -> "• "
          }
        val suffix = if (row.hasChildren) " (${row.descendantProjectCount})" else ""
        val trimmed = truncate("$indent$glyph${row.label}$suffix", maxChars - 2)
        if (i == selectedIdx) bold(green("▶ $trimmed")) else "  $trimmed"
      }
    return Text(lines.joinToString("\n"), overflowWrap = OverflowWrap.ELLIPSES)
  }

  private fun buildInspectorPane(
    index: BuildReportIndex,
    row: TreeRow?,
    tab: InspectorTab,
    scrollOffset: Int,
    maxRows: Int,
    maxChars: Int,
  ): Widget {
    if (row == null) return Text(yellow("Select a project."))
    val project = row.project
    if (project == null) {
      val summary =
        listOf(
          bold("Folder: ") + row.id,
          bold("Projects inside: ") + "${row.descendantProjectCount}",
          "",
          gray("Press → or l to expand, ← or h to collapse."),
        )
      return Text(summary.joinToString("\n"), overflowWrap = OverflowWrap.ELLIPSES)
    }
    val allLines = buildInspectorLines(index, project, tab, maxChars)
    val windowedLines =
      if (allLines.size > maxRows) {
        val visibleRows = (maxRows - 1).coerceAtLeast(1)
        val start = scrollOffset.coerceIn(0, (allLines.size - visibleRows).coerceAtLeast(0))
        val end = (start + visibleRows).coerceAtMost(allLines.size)
        val indicator = gray("── Lines ${start + 1}–$end of ${allLines.size} ([/PgUp ↑ · ]/PgDn ↓) ──")
        allLines.subList(start, end) + indicator
      } else {
        allLines
      }
    return Text(windowedLines.joinToString("\n").ifEmpty { gray("(none)") }, overflowWrap = OverflowWrap.ELLIPSES)
  }

  private fun buildInspectorLines(
    index: BuildReportIndex,
    project: ProjectBuildReport,
    tab: InspectorTab,
    maxChars: Int,
  ): List<String> = when (tab) {
    InspectorTab.OVERVIEW -> {
      overviewLines(index, project, maxChars)
    }

    InspectorTab.DEPENDENCIES -> {
      dependencyLines(index, project, maxChars)
    }

    InspectorTab.PLUGINS -> {
      pluginLines(project, maxChars)
    }

    InspectorTab.EXTENSIONS -> {
      project.extensions.map { ext ->
        val maxType = (maxChars - ext.name.length - EXT_PAD).coerceAtLeast(MIN_PROP_VALUE)
        "• ${cyan(ext.name)}: ${truncate(ext.type, maxType)}"
      }
    }

    InspectorTab.TASKS -> {
      taskLines(project, maxChars)
    }

    InspectorTab.GRAPH -> {
      graphLines(index, project, maxChars)
    }
  }

  private fun overviewLines(
    index: BuildReportIndex,
    project: ProjectBuildReport,
    maxChars: Int,
  ): List<String> {
    val pluginCount = if (project.pluginIds.isNotEmpty()) project.pluginIds.size else project.plugins.size
    val summary =
      "$pluginCount plugins · ${project.extensions.size} ext · " +
        "${project.dependencies.size} deps · ${project.tasks.size} tasks"
    val includedDir = index.includedBuildOf(project)?.dir
    val buildDesc = if (includedDir != null) "${project.buildName} ($includedDir)" else project.buildName
    val header =
      listOf(
        bold("Group: ") + project.group + bold("   Version: ") + project.version,
        bold("Path: ") + project.qualifiedId + bold("   Local: ") + project.localPath,
        bold("Build: ") + buildDesc + bold("   Dir: ") + index.relativeDirOf(project),
        bold("Counts: ") + summary,
        "",
      )
    val props =
      project.properties.entries
        .sortedBy { it.key.lowercase(Locale.ROOT) }
        .map { (k, v) ->
          val maxVal = (maxChars - k.length - PROP_PAD).coerceAtLeast(MIN_PROP_VALUE)
          "${cyan(k)} = ${truncate(v, maxVal)}"
        }
    return header + props
  }

  private fun dependencyLines(
    index: BuildReportIndex,
    project: ProjectBuildReport,
    maxChars: Int,
  ): List<String> {
    val incoming = index.incomingDependenciesOf(project)
    val out = mutableListOf<String>()
    out += bold("Incoming (← ${incoming.size}):")
    incoming.forEach { edge ->
      val badge = if (edge.isCompositeSubstitution) " [composite]" else ""
      out += "  ← ${green(truncate(edge.fromQualifiedId, maxChars - INCOMING_PAD))} [${edge.configuration}]$badge"
    }
    out += bold("Outgoing (→ ${project.dependencies.size}):")
    project.dependencies.forEach { dep ->
      val ver = if (dep.version.isNotEmpty()) ":${dep.version}" else ""
      out += "  → " + truncate("[${dep.configuration}] (${dep.kind}) ${dep.target}$ver", maxChars - EXT_PAD)
    }
    return out
  }

  private fun pluginLines(project: ProjectBuildReport, maxChars: Int): List<String> {
    val out = mutableListOf<String>()
    if (project.pluginIds.isNotEmpty()) {
      out += bold("Plugin IDs (${project.pluginIds.size}):")
      project.pluginIds.forEach { id ->
        out += "  • ${cyan(truncate(id, maxChars - EXT_PAD))}"
      }
    }
    if (project.plugins.isNotEmpty()) {
      out += bold("Plugin Classes (${project.plugins.size}):")
      project.plugins.forEach { cls ->
        out += "  • ${truncate(cls, maxChars - EXT_PAD)}"
      }
    }
    return out
  }

  private fun taskLines(project: ProjectBuildReport, maxChars: Int): List<String> {
    if (project.tasks.isEmpty()) return emptyList()
    val grouped =
      project.tasks
        .groupBy { it.group.ifEmpty { "other" }.lowercase(Locale.ROOT) }
        .toSortedMap()
    val out = mutableListOf<String>()
    for ((group, tasks) in grouped) {
      out += bold("[$group] (${tasks.size})")
      tasks.sortedBy { it.name }.forEach { task ->
        val desc = task.description.ifEmpty { task.type }
        out += "  • " + truncate("${task.name} — $desc", maxChars - EXT_PAD)
      }
    }
    return out
  }

  private fun graphLines(
    index: BuildReportIndex,
    project: ProjectBuildReport,
    maxChars: Int,
  ): List<String> {
    val out = mutableListOf(bold(project.qualifiedId))
    index.outgoingWorkspaceDependenciesOf(project).forEach { edge ->
      val badge = if (edge.isCompositeSubstitution) " [composite]" else ""
      out += "  ├─→ ${cyan(truncate("${edge.targetQualifiedId} (${edge.configuration})$badge", maxChars - GRAPH_PAD))}"
    }
    index.incomingDependenciesOf(project).forEach { edge ->
      val badge = if (edge.isCompositeSubstitution) " [composite]" else ""
      out += "  └─← ${green(truncate("${edge.fromQualifiedId} (${edge.configuration})$badge", maxChars - GRAPH_PAD))}"
    }
    return out
  }

  private fun truncate(text: String, maxLen: Int): String {
    if (maxLen <= 1) return ""
    return if (text.length <= maxLen) text else text.take(maxLen - 1) + "…"
  }

  private const val CHROME_ROWS: Int = 9
  private const val MIN_BODY_ROWS: Int = 8
  private const val LEFT_PANE_PERCENT: Int = 38
  private const val PERCENT_DIVISOR: Int = 100
  private const val MIN_LEFT_WIDTH: Int = 28
  private const val MAX_LEFT_WIDTH: Int = 52
  private const val MIN_RIGHT_WIDTH: Int = 40
  private const val BORDER_PADDING: Int = 4
  private const val CELL_PADDING: Int = 4
  private const val EXT_PAD: Int = 4
  private const val PROP_PAD: Int = 3
  private const val MIN_PROP_VALUE: Int = 10
  private const val INCOMING_PAD: Int = 16
  private const val GRAPH_PAD: Int = 6
}
