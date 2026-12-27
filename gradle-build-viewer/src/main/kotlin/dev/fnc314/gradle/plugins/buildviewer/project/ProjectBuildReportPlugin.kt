package dev.fnc314.gradle.plugins.buildviewer.project

import dev.fnc314.gradle.plugins.buildviewer.model.ProjectBuildReport
import dev.fnc314.gradle.plugins.buildviewer.model.ReportedDependency
import dev.fnc314.gradle.plugins.buildviewer.model.ReportedExtension
import dev.fnc314.gradle.plugins.buildviewer.model.ReportedTask
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.attributes.Attribute
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.util.Locale

/**
 * Gradle task that writes a self-reported JSON snapshot of a single project's
 * coordinates, properties, applied plugins, extensions, dependencies, and tasks.
 */
@DisableCachingByDefault(because = "Captures live project configuration metadata as JSON")
public abstract class ReportProjectBuildInfoTask : DefaultTask() {
  /**
   * Serialized JSON payload representing the project's evaluated Gradle model.
   */
  @get:Input
  public abstract val reportJson: Property<String>

  /**
   * Destination JSON file (defaults to `build/reports/build-info/project-report.json`).
   */
  @get:OutputFile
  public abstract val outputFile: RegularFileProperty

  /**
   * Writes [reportJson] to [outputFile].
   */
  @TaskAction
  public fun writeReport() {
    val target = outputFile.get().asFile
    target.parentFile?.mkdirs()
    target.writeText(reportJson.get())
  }
}

/**
 * Consumer-agnostic convention plugin allowing any Gradle project to self-report its
 * coordinates, official composite path, local path, workspace-relative directory,
 * properties, plugins, plugin IDs, extensions, outgoing dependencies, and registered tasks
 * into a JSON artifact exposed via the `buildReportElements` outgoing configuration.
 */
public class ProjectBuildReportPlugin : Plugin<Project> {
  override fun apply(target: Project) {
    val reportFile = target.layout.buildDirectory.file("reports/build-info/project-report.json")
    val reportTask =
      target.tasks.register("reportProjectBuildInfo", ReportProjectBuildInfoTask::class.java) { task ->
        task.group = "reporting"
        task.description =
          "Self-reports this project's Gradle properties, plugins, extensions, dependencies, and tasks as JSON."
        task.outputFile.set(reportFile)
        if (target.state.executed) {
          task.reportJson.set(JSON.encodeToString(buildProjectReport(target)))
        } else {
          target.afterEvaluate {
            task.reportJson.set(JSON.encodeToString(buildProjectReport(target)))
          }
        }
      }

    val reportElements =
      target.configurations.create(BUILD_REPORT_ELEMENTS_CONFIGURATION) { config ->
        config.isCanBeConsumed = true
        config.isCanBeResolved = false
        config.attributes.attribute(BUILD_REPORT_ATTRIBUTE, BUILD_REPORT_ATTRIBUTE_VALUE)
      }

    reportElements.outgoing.artifact(reportFile) { artifact ->
      artifact.builtBy(reportTask)
    }
  }

  private fun buildProjectReport(project: Project): ProjectBuildReport {
    val buildName = project.gradle.rootProject.name
    val localPath = project.path
    val isIncludedBuild = project.gradle.parent != null
    val fullPath =
      when {
        !isIncludedBuild -> localPath
        localPath == ":" -> ":$buildName"
        else -> ":$buildName$localPath"
      }
    val workspaceRootDir = resolveWorkspaceRootDir(project)
    val projectDirRel =
      runCatching {
        project.projectDir.relativeTo(workspaceRootDir).path.replace(File.separatorChar, '/').ifEmpty { "." }
      }.getOrDefault(project.projectDir.name)

    val pluginClasses = project.plugins.map { it::class.java }
    val plugins =
      pluginClasses
        .map { PluginIdResolver.normalizeImplementationClassName(it) }
        .distinct()
        .sorted()
    val pluginIds = PluginIdResolver.resolvePluginIds(pluginClasses)

    val extensions =
      project.extensions.extensionsSchema.elements
        .map { ReportedExtension(name = it.name, type = it.publicType.simpleName) }
        .sortedBy { it.name }

    val dependencies = collectDependencies(project)
    val tasks = collectTasks(project)
    val properties = collectSafeProperties(project, fullPath)

    return ProjectBuildReport(
      buildName = buildName,
      path = fullPath,
      localPath = localPath,
      name = project.name,
      group = project.group.toString(),
      version = project.version.toString(),
      projectDir = projectDirRel,
      plugins = plugins,
      pluginIds = pluginIds,
      extensions = extensions,
      dependencies = dependencies,
      tasks = tasks,
      properties = properties,
    )
  }

  private fun collectDependencies(project: Project): List<ReportedDependency> = project.configurations
    .flatMap { config ->
      config.dependencies.map { dep ->
        val kind = if (dep is ProjectDependency) "project" else "external"
        val targetPath =
          if (dep is ProjectDependency) {
            dep.path
          } else {
            listOfNotNull(dep.group, dep.name).joinToString(":")
          }
        ReportedDependency(
          configuration = config.name,
          kind = kind,
          group = dep.group.orEmpty(),
          name = dep.name,
          version = dep.version.orEmpty(),
          target = targetPath,
        )
      }
    }.distinct()
    .sortedWith(compareBy({ it.configuration }, { it.kind }, { it.target }))

  private fun collectTasks(project: Project): List<ReportedTask> = project.tasks.names
    .sorted()
    .mapNotNull { taskName ->
      runCatching {
        val t = project.tasks.named(taskName).get()
        ReportedTask(
          name = t.name,
          group = t.group.orEmpty(),
          description = t.description.orEmpty(),
          type = t::class.java.simpleName.removeSuffix("_Decorated"),
        )
      }.getOrNull()
    }

  private fun collectSafeProperties(project: Project, fullPath: String): Map<String, String> {
    val selectedProperties =
      buildMap<String, String> {
        put("name", project.name)
        put("group", project.group.toString())
        put("version", project.version.toString())
        put("path", fullPath)
        project.description?.let { put("description", it) }
        put("defaultTasks", project.defaultTasks.toString())
        put("status", project.status.toString())
        listOf("org.gradle.", "kotlin.", "android.").forEach { prefix ->
          putAll(project.providers.gradlePropertiesPrefixedBy(prefix).get())
        }
      }
    return filterSafeProperties(selectedProperties)
  }

  private fun resolveWorkspaceRootDir(project: Project): File {
    var current = project.gradle
    var parent = current.parent
    while (parent != null) {
      current = parent
      parent = current.parent
    }
    return current.rootProject.projectDir
  }

  /**
   * Shared constants and property filtering helpers for build-report outgoing/resolvable configurations.
   */
  public companion object {
    /** Outgoing consumable configuration name exposed by each reporting project. */
    public const val BUILD_REPORT_ELEMENTS_CONFIGURATION: String = "buildReportElements"

    /** Resolvable root configuration name used to collect project reports. */
    public const val BUILD_REPORT_CONFIGURATION: String = "buildReport"

    /** Custom Gradle attribute identifying build-report JSON artifacts. */
    public val BUILD_REPORT_ATTRIBUTE: Attribute<String> =
      Attribute.of("dev.fnc314.gradle.plugins.buildviewer.report", String::class.java)

    /** Attribute value for JSON build-report artifacts. */
    public const val BUILD_REPORT_ATTRIBUTE_VALUE: String = "project-report-json"

    private const val MAX_PROPERTY_LENGTH: Int = 160
    private const val MAX_REPORTED_PROPERTIES: Int = 40

    private val SAFE_PROPERTIES: Set<String> =
      setOf(
        "name",
        "group",
        "version",
        "path",
        "description",
        "defaultTasks",
        "status",
      )

    private val SENSITIVE_MARKERS: List<String> =
      listOf("token", "secret", "password", "key", "auth", "credential", "signing")

    private val JSON: Json = Json { prettyPrint = true }

    /**
     * Filters raw project properties to remove sensitive keys and multiline values (checked before truncation),
     * retaining core [SAFE_PROPERTIES] first within the 40-entry budget.
     *
     * @param rawProperties Candidate project property entries.
     * @return Filtered, truncated, and case-insensitively sorted map of safe properties.
     */
    internal fun filterSafeProperties(rawProperties: Map<String, String>): Map<String, String> {
      val safeEntries =
        rawProperties
          .filterKeys { key -> isSafePropertyKey(key) }
          .mapNotNull { (key, value) ->
            if (value.contains('\n') || value.contains('\r')) return@mapNotNull null
            key to value.take(MAX_PROPERTY_LENGTH)
          }
      val (coreEntries, prefixedEntries) = safeEntries.partition { (key, _) -> key in SAFE_PROPERTIES }
      val selected =
        (
          coreEntries.sortedBy { it.first.lowercase(Locale.ROOT) } +
            prefixedEntries.sortedBy { it.first.lowercase(Locale.ROOT) }
          ).take(MAX_REPORTED_PROPERTIES)
      return selected.sortedBy { it.first.lowercase(Locale.ROOT) }.toMap()
    }

    private fun isSafePropertyKey(key: String): Boolean {
      val lower = key.lowercase(Locale.ROOT)
      if (SENSITIVE_MARKERS.any { lower.contains(it) }) return false
      return key in SAFE_PROPERTIES ||
        key.startsWith("org.gradle.") ||
        key.startsWith("kotlin.") ||
        key.startsWith("android.")
    }
  }
}
