package dev.fnc314.gradle.plugins.buildviewer.project

import dev.fnc314.gradle.plugins.buildviewer.client.BuildReportClient
import dev.fnc314.gradle.plugins.buildviewer.model.BuildReportIndex
import dev.fnc314.gradle.plugins.buildviewer.model.IncludedBuildInfo
import dev.fnc314.gradle.plugins.buildviewer.model.ProjectBuildReport
import dev.fnc314.gradle.plugins.buildviewer.model.WorkspaceBuildReport
import dev.fnc314.gradle.plugins.buildviewer.settings.BuildViewerSettingsPlugin
import dev.fnc314.gradle.plugins.buildviewer.ui.BuildViewerApp
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.net.BindException
import java.util.concurrent.ExecutorService
import javax.inject.Inject

/**
 * Root DSL extension (`buildViewer { ... }`) registered by [RootBuildReportPlugin].
 *
 * @property rootProject Root Gradle project hosting the `buildReport` configuration.
 */
public abstract class RootBuildViewerExtension @Inject constructor(private val rootProject: Project) {
  /**
   * Registers every subproject of the root build on the `buildReport` configuration.
   * Call this only when opting in to automatic subproject collection in the root build script.
   */
  public fun collectAllSubprojects() {
    for (subproject in rootProject.subprojects) {
      rootProject.dependencies.add(
        ProjectBuildReportPlugin.BUILD_REPORT_CONFIGURATION,
        rootProject.project(subproject.path),
      )
    }
  }
}

/**
 * Consumer-agnostic root build-report aggregation plugin.
 *
 * Resolves `buildReportElements` across the root and included builds, registers
 * `buildViewer { collectAllSubprojects() }`, `:collectBuildReports` (merging project
 * reports with live `gradle.includedBuilds` topology into `workspace-report.json`),
 * `:serveBuildReport` (live loopback HTTP server), and `:viewBuildReport` (interactive TUI).
 */
public class RootBuildReportPlugin : Plugin<Project> {
  override fun apply(target: Project) {
    target.extensions.create(BuildViewerSettingsPlugin.EXTENSION_NAME, RootBuildViewerExtension::class.java, target)

    val reportConfig =
      target.configurations.create(ProjectBuildReportPlugin.BUILD_REPORT_CONFIGURATION) { config ->
        config.isCanBeConsumed = false
        config.isCanBeResolved = true
        config.isTransitive = false
        config.attributes.attribute(
          ProjectBuildReportPlugin.BUILD_REPORT_ATTRIBUTE,
          ProjectBuildReportPlugin.BUILD_REPORT_ATTRIBUTE_VALUE,
        )
      }

    val workspaceReportFile = target.layout.buildDirectory.file("reports/build-info/workspace-report.json")
    val rootFilterProp = target.providers.gradleProperty("buildReportRoot").orElse("")

    val collectTask =
      target.tasks.register("collectBuildReports", CollectBuildReportsTask::class.java) { task ->
        task.group = "reporting"
        task.description = "Collects self-reported JSON build metadata from included builds into workspace-report.json."
        task.workspaceName.set(target.name)
        task.projectReportFiles.from(reportConfig)
        val liveTopology =
          BuildViewerSettingsPlugin.extractIncludedBuilds(target.projectDir, target.gradle.includedBuilds)
        task.liveIncludedBuildsJson.set(JSON.encodeToString(liveTopology))
        task.rootFilter.set(rootFilterProp)
        task.outputFile.set(workspaceReportFile)
      }

    val portProp =
      target.providers
        .gradleProperty("buildReportPort")
        .map { it.toIntOrNull() ?: DEFAULT_PORT }
        .orElse(DEFAULT_PORT)

    target.tasks.register("serveBuildReport", ServeBuildReportTask::class.java) { task ->
      task.group = "reporting"
      task.description = "Serves workspace-report.json dynamically on a local loopback HTTP server (127.0.0.1)."
      task.dependsOn(collectTask)
      task.reportFile.set(workspaceReportFile)
      task.port.set(portProp)
    }

    registerViewTask(target, collectTask, workspaceReportFile, rootFilterProp)
  }

  private fun registerViewTask(
    target: Project,
    collectTask: org.gradle.api.tasks.TaskProvider<CollectBuildReportsTask>,
    workspaceReportFile: org.gradle.api.provider.Provider<org.gradle.api.file.RegularFile>,
    rootFilterProp: org.gradle.api.provider.Provider<String>,
  ) {
    val projectFilterProp = target.providers.gradleProperty("buildReportProject").orElse("")
    val summaryOnlyProp =
      target.providers
        .gradleProperty("buildReportSummary")
        .map { it.equals("true", true) }
        .orElse(false)
    val reportUrlProp = target.providers.gradleProperty("buildReportUrl").orElse("")
    val offlineProp =
      target.providers
        .gradleProperty("buildReportOffline")
        .map { it.equals("true", true) }
        .orElse(false)
    val ttyPathProp = target.providers.gradleProperty("buildReportTty").orElse("")

    target.tasks.register("viewBuildReport", ViewBuildReportTask::class.java) { task ->
      task.group = "reporting"
      task.description = "Launches the interactive terminal UI (or prints a summary) for workspace-report.json."
      val url = reportUrlProp.get()
      val useOffline = offlineProp.get() && workspaceReportFile.get().asFile.isFile
      if (url.isBlank() && !useOffline) {
        task.dependsOn(collectTask)
      }
      if (url.isBlank()) {
        task.reportFile.set(workspaceReportFile)
      }
      task.reportUrl.set(url)
      task.offline.set(offlineProp.get())
      task.ttyPath.set(ttyPathProp)
      task.rootScope.set(rootFilterProp)
      task.projectFilter.set(projectFilterProp)
      task.summaryOnly.set(summaryOnlyProp)
    }
  }

  /**
   * Constants for [RootBuildReportPlugin].
   */
  public companion object {
    /** Default loopback HTTP server port for `:serveBuildReport`. */
    public const val DEFAULT_PORT: Int = 8787

    private val JSON: Json = Json { prettyPrint = true }
  }
}

/**
 * Aggregates per-project `project-report.json` files and included-build topology
 * into a single `workspace-report.json` consumable by any downstream viewer or tool.
 */
@DisableCachingByDefault(because = "Aggregates live workspace build reports into a single JSON file")
public abstract class CollectBuildReportsTask : DefaultTask() {
  /**
   * Workspace root project name.
   */
  @get:Input
  public abstract val workspaceName: Property<String>

  /**
   * Per-project JSON report files resolved from `buildReport`.
   */
  @get:InputFiles
  @get:PathSensitive(PathSensitivity.NONE)
  public abstract val projectReportFiles: ConfigurableFileCollection

  /**
   * Optional `included-builds.json` topology file produced by `BuildViewerSettingsPlugin`.
   */
  @get:Optional
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  public abstract val topologyFile: RegularFileProperty

  /**
   * Live JSON-encoded `IncludedBuildInfo` list captured from `gradle.includedBuilds`.
   */
  @get:Input
  public abstract val liveIncludedBuildsJson: Property<String>

  /**
   * Optional workspace-relative directory prefix (`-PbuildReportRoot=...`) to narrow collected projects and included builds.
   */
  @get:Input
  public abstract val rootFilter: Property<String>

  /**
   * Aggregated workspace JSON output file.
   */
  @get:OutputFile
  public abstract val outputFile: RegularFileProperty

  /**
   * Merges all resolved project JSON reports into [outputFile].
   */
  @TaskAction
  public fun collectReports() {
    val json =
      Json {
        ignoreUnknownKeys = true
        prettyPrint = true
      }

    val allIncludedBuilds = resolveIncludedBuilds(json)
    val sortedByDirDesc =
      allIncludedBuilds
        .filter { it.dir.trim('/').let { dir -> dir.isNotEmpty() && dir != "." } }
        .sortedByDescending { it.dir.trim('/').length }

    val reportFiles = projectReportFiles.files.filter { it.isFile }.sortedBy { it.absolutePath }
    if (reportFiles.isEmpty()) {
      logger.warn(
        "No project build reports were resolved from configuration 'buildReport'. " +
          "Declare dependencies { buildReport(...) } or call buildViewer.collectAllSubprojects() in the root build script.",
      )
    }

    val normalizedRoot = rootFilter.get().trim().trim('/')
    val allProjects =
      reportFiles
        .mapNotNull { file -> decodeProjectReport(json, file) }
        .map { project -> reconcileProject(project, sortedByDirDesc) }
        .filter { project -> matchesRoot(project.projectDir, normalizedRoot) }
        .sortedWith(compareBy({ it.buildName }, { it.path }))

    val scopedIncludedBuilds =
      if (normalizedRoot.isEmpty() || normalizedRoot == ".") {
        allIncludedBuilds
      } else {
        allIncludedBuilds.filter { inc ->
          val incDir = inc.dir.trim('/')
          matchesRoot(incDir, normalizedRoot) ||
            allProjects.any { it.buildName == inc.name }
        }
      }

    val workspaceReport =
      WorkspaceBuildReport(
        workspaceName = workspaceName.get(),
        projectCount = allProjects.size,
        includedBuilds = scopedIncludedBuilds,
        projects = allProjects,
      )

    val target = outputFile.get().asFile
    target.parentFile?.mkdirs()
    target.writeText(json.encodeToString(workspaceReport))
    logger.lifecycle("Collected ${allProjects.size} project build reports into ${target.absolutePath}")
  }

  private fun resolveIncludedBuilds(json: Json): List<IncludedBuildInfo> {
    val liveText = liveIncludedBuildsJson.get().trim()
    val liveParsed =
      if (liveText.isNotEmpty()) {
        runCatching { json.decodeFromString<List<IncludedBuildInfo>>(liveText) }.getOrNull()
      } else {
        null
      }
    if (!liveParsed.isNullOrEmpty()) {
      return liveParsed
    }
    val file = topologyFile.orNull?.asFile?.takeIf { it.isFile } ?: return liveParsed.orEmpty()
    return runCatching {
      json.decodeFromString<List<IncludedBuildInfo>>(file.readText())
    }.onFailure { err ->
      logger.warn("Failed to parse included-build topology from ${file.absolutePath}: ${err.message}")
    }.getOrDefault(emptyList())
  }

  private fun decodeProjectReport(json: Json, file: File): ProjectBuildReport? {
    val text = file.readText().trim()
    if (text.isEmpty()) return null
    return try {
      json.decodeFromString<ProjectBuildReport>(text)
    } catch (e: SerializationException) {
      throw IllegalArgumentException("Failed to parse project build report from ${file.absolutePath}", e)
    }
  }

  private fun reconcileProject(
    project: ProjectBuildReport,
    sortedByDirDesc: List<IncludedBuildInfo>,
  ): ProjectBuildReport {
    val projectDir = project.projectDir.trim('/')
    val matched =
      sortedByDirDesc.firstOrNull { inc ->
        val incDir = inc.dir.trim('/')
        projectDir == incDir || projectDir.startsWith("$incDir/")
      } ?: return project
    val reconciledPath =
      if (project.localPath == ":") matched.officialPath else "${matched.officialPath}${project.localPath}"
    val updatedProperties =
      if ("path" in project.properties) {
        project.properties + ("path" to reconciledPath)
      } else {
        project.properties
      }
    return project.copy(
      buildName = matched.name,
      path = reconciledPath,
      properties = updatedProperties,
    )
  }

  private fun matchesRoot(path: String, normalizedRoot: String): Boolean {
    if (normalizedRoot.isEmpty() || normalizedRoot == ".") return true
    val cleanPath = path.trim('/')
    return cleanPath == normalizedRoot || cleanPath.startsWith("$normalizedRoot/")
  }
}

/**
 * Gradle task that serves `workspace-report.json` dynamically over HTTP on `127.0.0.1`.
 */
@DisableCachingByDefault(because = "Long-running local HTTP server task")
public abstract class ServeBuildReportTask : DefaultTask() {
  /**
   * Aggregated `workspace-report.json` file to serve dynamically from disk.
   */
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  public abstract val reportFile: RegularFileProperty

  /**
   * Loopback TCP port (`0` selects an ephemeral port).
   */
  @get:Input
  public abstract val port: Property<Int>

  /**
   * Starts the live-reloading loopback HTTP server and blocks until interrupted.
   */
  @TaskAction
  public fun serve() {
    val targetFile = reportFile.get().asFile
    val requestedPort = port.get()
    val server =
      try {
        startLoopbackReportServer(ReportPayloadProvider { targetFile.readBytes() }, requestedPort)
      } catch (e: BindException) {
        throw GradleException(
          "Port $requestedPort is already in use on 127.0.0.1. " +
            "Pass -PbuildReportPort=0 (ephemeral) or choose an available port.",
          e,
        )
      }
    val boundPort = server.address.port
    logger.lifecycle("Serving build report at http://127.0.0.1:$boundPort/api/build-report.json (Ctrl+C to stop)")
    try {
      Thread.sleep(Long.MAX_VALUE)
    } catch (_: InterruptedException) {
      Thread.currentThread().interrupt()
    } finally {
      server.stop(0)
      (server.executor as? ExecutorService)?.shutdownNow()
    }
  }
}

/**
 * Gradle task that launches the interactive terminal UI (or prints a non-interactive summary)
 * for the collected `workspace-report.json` or a live `-PbuildReportUrl` endpoint.
 */
@DisableCachingByDefault(because = "Interactive terminal viewer task")
public abstract class ViewBuildReportTask : DefaultTask() {
  /**
   * Aggregated `workspace-report.json` file to inspect when [reportUrl] is blank.
   */
  @get:Optional
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  public abstract val reportFile: RegularFileProperty

  /**
   * Optional HTTP loopback URL (`-PbuildReportUrl=...`) to fetch live reports from.
   */
  @get:Optional
  @get:Input
  public abstract val reportUrl: Property<String>

  /**
   * When `true` (`-PbuildReportOffline=true`), reuses the existing [reportFile] without triggering collection.
   */
  @get:Input
  public abstract val offline: Property<Boolean>

  /**
   * Optional explicit TTY device path (`-PbuildReportTty=...`) for interactive mode inside Gradle.
   */
  @get:Optional
  @get:Input
  public abstract val ttyPath: Property<String>

  /**
   * Optional workspace-relative root directory to scope visible projects (`-PbuildReportRoot=...`).
   */
  @get:Input
  public abstract val rootScope: Property<String>

  /**
   * Optional initial project filter query (`-PbuildReportProject=...`).
   */
  @get:Input
  public abstract val projectFilter: Property<String>

  /**
   * When `true` (`-PbuildReportSummary=true`), prints a concise non-interactive summary and exits.
   */
  @get:Input
  public abstract val summaryOnly: Property<Boolean>

  /**
   * Loads the report from [reportUrl] or [reportFile] and launches [BuildViewerApp] in summary or interactive mode.
   */
  @TaskAction
  public fun view() {
    val scope = rootScope.get()
    val url = reportUrl.orNull.orEmpty().trim()
    val client = BuildReportClient()
    val loader: () -> BuildReportIndex =
      if (url.isNotEmpty()) {
        val urlLoader: () -> BuildReportIndex = { BuildReportIndex(client.fetchFromUrl(url), rootScope = scope) }
        urlLoader
      } else {
        val file = requireNotNull(reportFile.orNull?.asFile) { "Missing build report file input." }
        val fileLoader: () -> BuildReportIndex = { BuildReportIndex(client.loadFromFile(file), rootScope = scope) }
        fileLoader
      }
    val index = loader()
    val app = BuildViewerApp(reloader = loader).withTtyPath(ttyPath.orNull?.takeIf { it.isNotBlank() })
    if (summaryOnly.get()) {
      app.printSummary(index)
    } else {
      app.runInteractive(initialIndex = index, initialFilter = projectFilter.get())
    }
  }
}
