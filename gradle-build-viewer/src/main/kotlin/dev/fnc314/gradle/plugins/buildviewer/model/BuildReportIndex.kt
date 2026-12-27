package dev.fnc314.gradle.plugins.buildviewer.model

/**
 * A reverse (incoming) dependency edge showing which project depends on a target project.
 *
 * @property fromQualifiedId Qualified ID of the depending project.
 * @property configuration Configuration through which the dependency is declared.
 * @property isCompositeSubstitution `true` when resolved across included builds via Maven `(group, name)` coordinates.
 */
public data class IncomingDependency(
  public val fromQualifiedId: String,
  public val configuration: String,
  public val isCompositeSubstitution: Boolean = false,
)

/**
 * A resolved outgoing workspace dependency edge (intra-build `project(...)` or cross-build composite substitution).
 *
 * @property targetQualifiedId Canonical qualified ID of the target workspace project.
 * @property configuration Configuration through which the dependency is declared.
 * @property isCompositeSubstitution `true` when resolved across included builds via Maven `(group, name)` coordinates.
 */
public data class OutgoingWorkspaceDependency(
  public val targetQualifiedId: String,
  public val configuration: String,
  public val isCompositeSubstitution: Boolean = false,
)

/**
 * Analytical index over a [WorkspaceBuildReport], grouping projects by included build
 * and pre-computing both intra-build and cross-included-build dependency directions.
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

  private val includedBuildsByDirDesc: List<IncludedBuildInfo> =
    report.includedBuilds
      .filter { it.dir.trim('/').let { dir -> dir.isNotEmpty() && dir != "." } }
      .sortedByDescending { it.dir.trim('/').length }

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

  private val incomingByTarget: Map<String, List<IncomingDependency>>
  private val outgoingBySource: Map<String, List<OutgoingWorkspaceDependency>>

  init {
    val coordinateIndex =
      allProjects
        .filter { it.group.isNotBlank() && it.name.isNotBlank() }
        .groupBy { it.group to it.name }
    val incoming = mutableMapOf<String, MutableList<IncomingDependency>>()
    val outgoing = mutableMapOf<String, MutableList<OutgoingWorkspaceDependency>>()

    for (project in allProjects) {
      indexProjectDependencies(project, coordinateIndex, incoming, outgoing)
    }

    incomingByTarget =
      incoming.mapValues { (_, list) ->
        list.distinct().sortedWith(compareBy({ it.fromQualifiedId }, { it.configuration }))
      }
    outgoingBySource =
      outgoing.mapValues { (_, list) ->
        list.distinct().sortedWith(compareBy({ it.targetQualifiedId }, { it.configuration }))
      }
  }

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
   * Returns the official [IncludedBuildInfo] for [project]'s build, matching by build name
   * first and falling back to longest workspace-relative directory prefix.
   *
   * @param project Target project.
   * @return Matching [IncludedBuildInfo] or `null`.
   */
  public fun includedBuildOf(project: ProjectBuildReport): IncludedBuildInfo? {
    includedBuildsByName[project.buildName]?.let { return it }
    val dir = project.projectDir.trim('/')
    if (dir.isEmpty() || dir == ".") return null
    return includedBuildsByDirDesc.firstOrNull { inc ->
      val incDir = inc.dir.trim('/')
      dir == incDir || dir.startsWith("$incDir/")
    }
  }

  /**
   * Returns all workspace projects that depend on [project] (intra-build or composite GAV substitution).
   *
   * @param project Target project to inspect.
   * @return Sorted list of [IncomingDependency] edges pointing to [project].
   */
  public fun incomingDependenciesOf(project: ProjectBuildReport): List<IncomingDependency> =
    incomingByTarget[project.qualifiedId].orEmpty()

  /**
   * Returns all resolved workspace dependency edges declared by [project] (intra-build or composite GAV substitution).
   *
   * @param project Source project to inspect.
   * @return Sorted list of [OutgoingWorkspaceDependency] edges originating from [project].
   */
  public fun outgoingWorkspaceDependenciesOf(project: ProjectBuildReport): List<OutgoingWorkspaceDependency> =
    outgoingBySource[project.qualifiedId].orEmpty()

  /**
   * Filters [allProjects] by a case-insensitive substring match against build name, path, name, group, or directory.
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
        project.name.contains(trimmed, ignoreCase = true) ||
        project.group.contains(trimmed, ignoreCase = true) ||
        project.projectDir.contains(trimmed, ignoreCase = true)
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

    root.computeCounts()
    val rows = mutableListOf<TreeRow>()
    for (buildNode in root.children.values.sortedBy { it.label }) {
      walkTree(buildNode, 0, autoExpand, expandedIds, rows)
    }
    return rows
  }

  private fun indexProjectDependencies(
    project: ProjectBuildReport,
    coordinateIndex: Map<Pair<String, String>, List<ProjectBuildReport>>,
    incoming: MutableMap<String, MutableList<IncomingDependency>>,
    outgoing: MutableMap<String, MutableList<OutgoingWorkspaceDependency>>,
  ) {
    for (dep in project.dependencies) {
      if (dep.kind == "project") {
        val targetKey = resolveIntraBuildTargetKey(project.buildName, dep.target)
        incoming.getOrPut(targetKey) { mutableListOf() }
          .add(IncomingDependency(project.qualifiedId, dep.configuration, isCompositeSubstitution = false))
        outgoing.getOrPut(project.qualifiedId) { mutableListOf() }
          .add(OutgoingWorkspaceDependency(targetKey, dep.configuration, isCompositeSubstitution = false))
      } else if (dep.group.isNotBlank() && dep.name.isNotBlank()) {
        val targets = coordinateIndex[dep.group to dep.name].orEmpty()
        for (target in targets) {
          if (target.qualifiedId != project.qualifiedId) {
            incoming.getOrPut(target.qualifiedId) { mutableListOf() }
              .add(IncomingDependency(project.qualifiedId, dep.configuration, isCompositeSubstitution = true))
            outgoing.getOrPut(project.qualifiedId) { mutableListOf() }
              .add(OutgoingWorkspaceDependency(target.qualifiedId, dep.configuration, isCompositeSubstitution = true))
          }
        }
      }
    }
  }

  private fun resolveIntraBuildTargetKey(buildName: String, target: String): String = when {
    target == ":$buildName" || target.startsWith(":$buildName:") -> target
    target == ":" -> ":$buildName"
    else -> ":$buildName$target"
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
        descendantProjectCount = node.descendantProjectCount,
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

/**
 * Mutable intermediate tree node used while building [TreeRow] projections.
 *
 * @property id Unique hierarchical node ID.
 * @property label Short segment label.
 * @property parentId Parent node ID, or `null` for top-level included builds.
 * @property project Associated [ProjectBuildReport] if this node represents a Gradle project.
 * @property descendantProjectCount Memoized count of projects at or beneath this node.
 * @property children Child nodes keyed by node ID.
 */
private class MutableTreeNode(
  internal val id: String,
  internal val label: String,
  internal val parentId: String?,
  internal var project: ProjectBuildReport? = null,
  internal var descendantProjectCount: Int = 0,
  internal val children: MutableMap<String, MutableTreeNode> = linkedMapOf(),
) {
  /** Returns an existing child node for [id] or creates and registers a new one. */
  internal fun child(
    id: String,
    label: String,
    parentId: String?,
  ): MutableTreeNode = children.getOrPut(id) { MutableTreeNode(id, label, parentId) }

  /** Computes and caches descendant project counts bottom-up in a single pass. */
  internal fun computeCounts(): Int {
    var total = if (project != null) 1 else 0
    for (child in children.values) {
      total += child.computeCounts()
    }
    descendantProjectCount = total
    return total
  }
}
