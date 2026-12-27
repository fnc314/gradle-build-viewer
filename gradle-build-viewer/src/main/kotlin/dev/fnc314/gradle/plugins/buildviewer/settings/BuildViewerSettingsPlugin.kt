package dev.fnc314.gradle.plugins.buildviewer.settings

import dev.fnc314.gradle.plugins.buildviewer.model.IncludedBuildInfo
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.gradle.api.Plugin
import org.gradle.api.initialization.IncludedBuild
import org.gradle.api.initialization.Settings
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import java.io.File
import javax.inject.Inject

/**
 * Extension for configuring [BuildViewerSettingsPlugin] in `settings.gradle.kts`.
 *
 * @property autoApply When `true`, registers `gradle.beforeProject` to auto-apply
 *   `dev.fnc314.gradle.plugins.build-viewer.project` to eligible projects in this build.
 *   Defaults to `false` to remain 100% compatible with Gradle Isolated Projects.
 * @property includeRootProject When [autoApply] is `true`, controls whether the root project
 *   of this build also receives the project reporting plugin. Defaults to `true`.
 */
public abstract class BuildViewerSettingsExtension @Inject constructor(objects: ObjectFactory) {
  /**
   * Conditionally enables automatic application of the project build-report plugin
   * via `gradle.beforeProject`. Defaults to `false`.
   */
  public val autoApply: Property<Boolean> = objects.property(Boolean::class.java).convention(false)

  /**
   * Controls whether the build's root project is included when [autoApply] is `true`.
   * Defaults to `true` so standalone single-project and included builds self-report consistently.
   */
  public val includeRootProject: Property<Boolean> = objects.property(Boolean::class.java).convention(true)
}

/**
 * Gradle `Settings` plugin that captures the official `includeBuild(...)` topology
 * (`name`, physical `dir` relative to the workspace root, and `officialPath`) into
 * `build/reports/build-info/included-builds.json` and optionally auto-applies the
 * project reporting plugin when `buildViewer { autoApply.set(true) }` is configured.
 */
public class BuildViewerSettingsPlugin : Plugin<Settings> {
  override fun apply(target: Settings) {
    val extension =
      target.extensions.create(
        EXTENSION_NAME,
        BuildViewerSettingsExtension::class.java,
      )

    target.gradle.projectsLoaded { loadedGradle ->
      val rootDir = loadedGradle.rootProject.projectDir
      val includedBuilds = extractIncludedBuilds(rootDir, loadedGradle.includedBuilds)
      val topologyFile = File(rootDir, TOPOLOGY_RELATIVE_PATH)
      topologyFile.parentFile?.mkdirs()
      topologyFile.writeText(JSON.encodeToString(includedBuilds))
    }

    target.gradle.settingsEvaluated { evaluatedSettings ->
      if (extension.autoApply.getOrElse(false)) {
        evaluatedSettings.gradle.beforeProject { project ->
          val shouldApply =
            extension.includeRootProject.getOrElse(true) ||
              project.parent != null ||
              evaluatedSettings.gradle.parent != null
          if (shouldApply) {
            project.plugins.apply(PROJECT_REPORT_PLUGIN_ID)
          }
        }
      }
    }
  }

  /**
   * Constants and shared topology helpers for [BuildViewerSettingsPlugin].
   */
  public companion object {
    /** Name of the settings DSL extension (`buildViewer { ... }`). */
    public const val EXTENSION_NAME: String = "buildViewer"

    /** Relative path from workspace root where included-build topology JSON is written. */
    public const val TOPOLOGY_RELATIVE_PATH: String = "build/reports/build-info/included-builds.json"

    /** Plugin ID of the project build-report plugin applied when [BuildViewerSettingsExtension.autoApply] is `true`. */
    public const val PROJECT_REPORT_PLUGIN_ID: String = "dev.fnc314.gradle.plugins.build-viewer.project"

    private val JSON: Json = Json { prettyPrint = true }

    /**
     * Converts Gradle [IncludedBuild] descriptors into sorted [IncludedBuildInfo] records relative to [rootDir].
     *
     * @param rootDir Workspace root project directory.
     * @param includedBuilds Live Gradle included builds collection.
     * @return Sorted list of [IncludedBuildInfo] entries.
     */
    public fun extractIncludedBuilds(
      rootDir: File,
      includedBuilds: Collection<IncludedBuild>,
    ): List<IncludedBuildInfo> = includedBuilds
      .map { included ->
        val relDir =
          runCatching {
            included.projectDir.relativeTo(rootDir).path.replace(File.separatorChar, '/').ifEmpty { "." }
          }.getOrDefault(included.projectDir.name)
        IncludedBuildInfo(
          name = included.name,
          dir = relDir,
          officialPath = ":${included.name}",
        )
      }.sortedBy { it.name }
  }
}
