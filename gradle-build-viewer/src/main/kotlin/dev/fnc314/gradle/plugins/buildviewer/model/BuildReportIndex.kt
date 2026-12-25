package dev.fnc314.gradle.plugins.buildviewer.model

/**
 * A reverse (incoming) dependency edge showing which project depends on a target project.
 *
 * @property fromQualifiedId Qualified ID of the depending project.
 * @property configuration Configuration through which the dependency is declared.
 */
public data class IncomingDependency(public val fromQualifiedId: String, public val configuration: String)

/**
 * Analytical index over a [WorkspaceBuildReport], grouping projects by included build
 * and pre-computing reverse (incoming) dependency directions.
 *
 * @property report Underlying [WorkspaceBuildReport].
 * @property rootScope Optional workspace-relative root directory to narrow visible projects.
 */
public class BuildReportIndex(public val report: WorkspaceBuildReport, public val rootScope: String = "") {
  /**
   * Normalized workspace-relative root scope (`""` means repository root).
   */
  public val normalizedRoot: String = rootScope.trim().trim('/').let { if (it == ".") "" else it }

  private val includedBuildsByName: Map<String, IncludedBuildInfo> =
    report.includedBuilds.associateBy { it.name }

  private val scopedProjects: List<ProjectBuildReport> =
    if (normalizedRoot.isEmpty()) {
      report.projects
    } else {
      report.projects.filter { project ->
        val dir = project.projectDir.trim('/')
        dir == normalizedRoot || dir.startsWith("$normalizedRoot/")
      }
    }

  /**
   * Projects grouped by [ProjectBuildReport.buildName], sorted alphabetically.
   */
  public val projectsByBuild: Map<String, List<ProjectBuildReport>> =
    scopedProjects
      .groupBy { it.buildName }
      .toSortedMap()
      .mapValues { (_, list) -> list.sortedBy { it.path } }

  /**
   * Flat ordered list of all projects across all included builds within [normalizedRoot].
   */
  public val allProjects: List<ProjectBuildReport> =
    projectsByBuild.values.flatten()

  /**
   * Returns [project]'s directory relative to [normalizedRoot] (or workspace root if unscoped).
   *
   * @param project Target project.
   * @return Relative directory path.
   */
  public fun relativeDirOf(project: ProjectBuildReport): String {
    val dir = project.projectDir.trim('/')
    if (normalizedRoot.isEmpty()) return dir.ifEmpty { "." }
    if (dir == normalizedRoot) return "."
    return dir.removePrefix("$normalizedRoot/").ifEmpty { "." }
  }

  /**
   * Returns the official [IncludedBuildInfo] for [project]'s build, if available.
   *
   * @param project Target project.
   * @return Matching [IncludedBuildInfo] or `null`.
   */
  public fun includedBuildOf(project: ProjectBuildReport): IncludedBuildInfo? = includedBuildsByName[project.buildName]

  private val incomingByTarget: Map<String, List<IncomingDependency>> =
    buildMap<String, MutableList<IncomingDependency>> {
      for (project in allProjects) {
        for (dep in project.dependencies) {
          if (dep.kind == "project") {
            val targetKey =
              if (dep.target == ":${project.buildName}" || dep.target.startsWith(":${project.buildName}:")) {
                dep.target
              } else {
                ":${project.buildName}${dep.target}"
              }
            getOrPut(targetKey) { mutableListOf() }
              .add(IncomingDependency(project.qualifiedId, dep.configuration))
          }
        }
      }
    }.mapValues { (_, list) -> list.distinct().sortedBy { it.fromQualifiedId } }

  /**
   * Returns all projects that declare a project dependency on [project].
   *
   * @param project Target project to inspect.
   * @return Sorted list of [IncomingDependency] edges pointing to [project].
   */
  public fun incomingDependenciesOf(project: ProjectBuildReport): List<IncomingDependency> =
    incomingByTarget[project.qualifiedId].orEmpty()

  /**
   * Filters [allProjects] by a case-insensitive substring match against build name, path, or group.
   *
   * @param query Search query; blank returns all projects.
   * @return Matching projects in deterministic order.
   */
  public fun filterProjects(query: String): List<ProjectBuildReport> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return allProjects
    return allProjects.filter { project ->
      project.buildName.contains(trimmed, ignoreCase = true) ||
        project.path.contains(trimmed, ignoreCase = true) ||
        project.group.contains(trimmed, ignoreCase = true)
    }
  }

  /**
   * Builds a flattened list of visible [TreeRow] items for a Finder/IntelliJ-style collapsible tree.
   *
   * @param query Optional substring filter; when non-blank, matching branches auto-expand.
   * @param expandedIds Set of currently expanded folder node IDs.
   * @return Ordered list of visible [TreeRow] entries.
   */
  public fun buildVisibleTree(query: String, expandedIds: Set<String>): List<TreeRow> {
    val filtered = filterProjects(query)
    val autoExpand = query.isNotBlank()
    val root = MutableTreeNode(id = "", label = "", parentId = null)

    for (project in filtered) {
      val buildLabel = project.buildName
      val buildNode = root.child(id = buildLabel, label = buildLabel, parentId = null)
      val relativePath = project.qualifiedId.removePrefix(":$buildLabel")
      val segments = relativePath.split(':').filter { it.isNotEmpty() }
      var current = buildNode
      for ((idx, segment) in segments.withIndex()) {
        val nextId = "${current.id}:$segment"
        val next = current.child(id = nextId, label = segment, parentId = current.id)
        if (idx == segments.lastIndex) {
          next.project = project
        }
        current = next
      }
      if (segments.isEmpty()) {
        buildNode.project = project
      }
    }

    val rows = mutableListOf<TreeRow>()
    for (buildNode in root.children.values.sortedBy { it.label }) {
      walkTree(buildNode, 0, autoExpand, expandedIds, rows)
    }
    return rows
  }

  private fun walkTree(
    node: MutableTreeNode,
    depth: Int,
    autoExpand: Boolean,
    expandedIds: Set<String>,
    rows: MutableList<TreeRow>,
  ) {
    val hasChildren = node.children.isNotEmpty()
    val isExpanded = hasChildren && (autoExpand || node.id in expandedIds)
    rows +=
      TreeRow(
        id = node.id,
        parentId = node.parentId,
        label = node.label,
        depth = depth,
        hasChildren = hasChildren,
        isExpanded = isExpanded,
        project = node.project,
        descendantProjectCount = node.countProjects(),
      )
    if (isExpanded) {
      for (child in node.children.values.sortedBy { it.label }) {
        walkTree(child, depth + 1, autoExpand, expandedIds, rows)
      }
    }
  }
}

/**
 * A single visible row in the collapsible Finder/IntelliJ-style project tree.
 *
 * @property id Unique hierarchical node ID.
 * @property parentId Parent node ID, or `null` for top-level included builds.
 * @property label Short display name for this path segment.
 * @property depth Indentation depth (`0` for included builds).
 * @property hasChildren Whether this node has nested child segments.
 * @property isExpanded Whether children are currently visible.
 * @property project Associated [ProjectBuildReport] if this node is a Gradle project.
 * @property descendantProjectCount Total number of Gradle projects under this node.
 */
public data class TreeRow(
  public val id: String,
  public val parentId: String?,
  public val label: String,
  public val depth: Int,
  public val hasChildren: Boolean,
  public val isExpanded: Boolean,
  public val project: ProjectBuildReport?,
  public val descendantProjectCount: Int,
)

private class MutableTreeNode(
  val id: String,
  val label: String,
  val parentId: String?,
  var project: ProjectBuildReport? = null,
  val children: MutableMap<String, MutableTreeNode> = linkedMapOf(),
) {
  /** Returns an existing child node for [id] or creates and registers a new one. */
  fun child(
    id: String,
    label: String,
    parentId: String?,
  ): MutableTreeNode = children.getOrPut(id) { MutableTreeNode(id, label, parentId) }

  /** Counts all Gradle projects at or beneath this tree node. */
  fun countProjects(): Int = (if (project != null) 1 else 0) + children.values.sumOf { it.countProjects() }
}
