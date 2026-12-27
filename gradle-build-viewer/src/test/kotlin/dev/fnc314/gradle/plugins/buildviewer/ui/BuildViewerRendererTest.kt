package dev.fnc314.gradle.plugins.buildviewer.ui

import com.github.ajalt.mordant.rendering.AnsiLevel
import com.github.ajalt.mordant.terminal.Terminal
import dev.fnc314.gradle.plugins.buildviewer.model.BuildReportIndex
import dev.fnc314.gradle.plugins.buildviewer.model.IncludedBuildInfo
import dev.fnc314.gradle.plugins.buildviewer.model.ProjectBuildReport
import dev.fnc314.gradle.plugins.buildviewer.model.ReportedDependency
import dev.fnc314.gradle.plugins.buildviewer.model.ReportedTask
import dev.fnc314.gradle.plugins.buildviewer.model.WorkspaceBuildReport
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Unit tests for [BuildViewerRenderer] verifying accurate header counts, task grouping,
 * scrolling indicators, plugin IDs, and composite dependency rendering.
 */
internal class BuildViewerRendererTest {
  private val plainTerminal: Terminal = Terminal(ansiLevel = AnsiLevel.NONE, width = 120, height = 24)

  /** Verifies header displays project counts rather than tree row counts and shows `Explorer (0/0)` when empty. */
  @Test
  internal fun displaysAccurateProjectAndExplorerCounts() {
    val index = sampleIndex()
    val expandedRows = index.buildVisibleTree("", expandedIds = setOf("frontend", "frontend:apps"))
    val expandedFrame = render(index, expandedRows, 2, 0, InspectorTab.OVERVIEW, "", 24)
    assertTrue(expandedFrame.contains("0 included · 2/2 projects"), expandedFrame)

    val emptyFrame = render(index, emptyList(), 0, 0, InspectorTab.OVERVIEW, "missing", 24)
    assertTrue(emptyFrame.contains("Explorer (0/0)"), emptyFrame)
  }

  /** Verifies tasks are grouped by task group and scroll windowing updates the rendered slice. */
  @Test
  internal fun groupsTasksAndWindowsScrollableInspector() {
    val index = sampleTasksIndex()
    val rows = index.buildVisibleTree("", expandedIds = setOf("ws"))
    val appIdx = rows.indexOfFirst { it.project != null }

    val topFrame = render(index, rows, 1, appIdx, InspectorTab.TASKS, "", 22)
    assertTrue(topFrame.contains("[build] (15)"), topFrame)
    assertTrue(topFrame.contains("Lines 1–"), topFrame)

    val maxScroll =
      BuildViewerRenderer.maxInspectorScroll(
        index,
        rows[appIdx],
        InspectorTab.TASKS,
        height = 22,
        width = 120,
      )
    val scrolledFrame = render(index, rows, 1, appIdx, InspectorTab.TASKS, "", 22, maxScroll)
    assertTrue(scrolledFrame.contains("task9") || scrolledFrame.contains("task29"), scrolledFrame)

    val pluginsFrame = render(index, rows, 1, appIdx, InspectorTab.PLUGINS, "", 22)
    assertTrue(pluginsFrame.contains("Plugin IDs (1):"), pluginsFrame)
    assertTrue(pluginsFrame.contains("org.gradle.java-library"), pluginsFrame)
  }

  /** Verifies `2:Deps` renders more than 5 incoming edges and `6:Graph` labels composite cross-build edges. */
  @Test
  internal fun rendersAllIncomingEdgesAndCompositeGraphLabels() {
    val index = sampleCompositeHubIndex()
    val rows = index.buildVisibleTree("", expandedIds = emptySet())
    val sharedIdx = rows.indexOfFirst { it.id == "shared" }

    val depsFrame = render(index, rows, 8, sharedIdx, InspectorTab.DEPENDENCIES, "", 30)
    assertTrue(depsFrame.contains("Incoming (← 7):"), depsFrame)
    assertTrue(depsFrame.contains("svc7"), depsFrame)
    assertTrue(depsFrame.contains("[composite]"), depsFrame)

    val graphFrame = render(index, rows, 8, sharedIdx, InspectorTab.GRAPH, "", 30)
    assertTrue(graphFrame.contains("[composite]"), graphFrame)
  }

  private fun render(
    index: BuildReportIndex,
    rows: List<dev.fnc314.gradle.plugins.buildviewer.model.TreeRow>,
    matchedCount: Int,
    selectedIdx: Int,
    tab: InspectorTab,
    filter: String,
    height: Int,
    scroll: Int = 0,
  ): String = plainTerminal.render(
    BuildViewerRenderer.buildLayout(
      ViewerRenderSnapshot(
        index = index,
        rows = rows,
        matchedProjectCount = matchedCount,
        selectedIdx = selectedIdx,
        activeTab = tab,
        filter = filter,
        inspectorScroll = scroll,
        width = 120,
        height = height,
      ),
    ),
  )

  private fun sampleIndex(): BuildReportIndex {
    val core = ProjectBuildReport(buildName = "frontend", path = ":core:data", name = "data")
    val app = ProjectBuildReport(buildName = "frontend", path = ":apps:android", name = "android")
    return BuildReportIndex(WorkspaceBuildReport("sample", 2, projects = listOf(core, app)))
  }

  private fun sampleTasksIndex(): BuildReportIndex {
    val tasks =
      (1..30).map { idx ->
        ReportedTask(
          name = "task$idx",
          group = if (idx <= 15) "build" else "verification",
          description = "Task description $idx",
        )
      }
    val project =
      ProjectBuildReport(
        buildName = "ws",
        path = ":app",
        name = "app",
        tasks = tasks,
        pluginIds = listOf("org.gradle.java-library"),
        plugins = listOf("org.gradle.api.plugins.JavaLibraryPlugin"),
      )
    return BuildReportIndex(WorkspaceBuildReport("ws", 1, projects = listOf(project)))
  }

  private fun sampleCompositeHubIndex(): BuildReportIndex {
    val included = IncludedBuildInfo(name = "shared", dir = "shared", officialPath = ":shared")
    val lib =
      ProjectBuildReport(
        buildName = "shared",
        path = ":shared",
        localPath = ":",
        name = "shared",
        group = "com.example",
        version = "1.0",
        projectDir = "shared",
      )
    val consumers =
      (1..7).map { idx ->
        ProjectBuildReport(
          buildName = "root",
          path = ":svc$idx",
          localPath = ":svc$idx",
          name = "svc$idx",
          group = "com.example",
          version = "1.0",
          projectDir = "svc$idx",
          dependencies = listOf(
            ReportedDependency(
              configuration = "implementation",
              kind = "external",
              group = "com.example",
              name = "shared",
              version = "1.0",
              target = "com.example:shared",
            ),
          ),
        )
      }
    val report =
      WorkspaceBuildReport(
        workspaceName = "ws",
        projectCount = 8,
        includedBuilds = listOf(included),
        projects = listOf(lib) + consumers,
      )
    return BuildReportIndex(report)
  }
}
