# Module gradle-build-viewer

Gradle plugins, standalone CLI, and interactive terminal UI for self-reporting, aggregating, serving, and exploring composite Gradle build metadata as JSON.

## Consumer guide

For source navigation, coding standards, development workflows, and agent/contributor instructions, see the [repository guide](https://github.com/fnc314/gradle-build-viewer/blob/main/AGENTS.md). Plugin IDs and the report schema are defined in the Gradle plugin module and its [serializable models](https://github.com/fnc314/gradle-build-viewer/tree/main/gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer).

### Plugins and tasks

| Plugin ID | Task | Consumer result |
| --- | --- | --- |
| `dev.fnc314.gradle.plugins.build-viewer.settings` | No task; settings lifecycle callback. | Writes `build/reports/build-info/included-builds.json` with included-build names, workspace-relative directories, and root-invocable paths using `layout.buildDirectory`. `buildViewer { autoApply.set(true); includeRootProject.set(true) }` optionally applies the project plugin to all projects. |
| `dev.fnc314.gradle.plugins.build-viewer.project` | `reportProjectBuildInfo` on each project where applied. | Lazily writes that project's `build/reports/build-info/project-report.json` (including `pluginIds` and `plugins`) and publishes it as a `buildReportElements` outgoing artifact without realizing unrelated tasks. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | `collectBuildReports` on the root project. | Resolves reports declared on `buildReport` (or via `buildViewer.collectAllSubprojects()`), reconciles included-build identities/paths from live `gradle.includedBuilds` topology, and writes `build/reports/build-info/workspace-report.json`. `-PbuildReportRoot=<prefix>` filters both projects and `includedBuilds`. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | `serveBuildReport` on the root project. | Depends on collection and serves fresh `workspace-report.json` bytes from disk on `GET`/`HEAD` `http://127.0.0.1:8787/api/build-report.json` (`Cache-Control: no-store`), discovery JSON at `/`, and `ok` at `/health`. Set `-PbuildReportPort=<port>` (`0` ephemeral). Loopback only. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | `viewBuildReport` on the root project. | Launches the interactive Vim-like terminal UI (falling back cleanly to summary in headless daemons or when `-PbuildReportSummary=true`). Supports `-PbuildReportRoot=<prefix>`, `-PbuildReportProject=<query>`, `-PbuildReportUrl=<http-url>`, `-PbuildReportOffline=true`, and `-PbuildReportTty=<path>`. |

Apply the settings and root plugins in the corresponding build files, apply the project plugin to projects to report, then add each desired artifact to `dependencies { buildReport(...) }` (or call `buildViewer.collectAllSubprojects()` for root-build subprojects). See `samples/basic/` and `samples/composite-build/` in the repository for complete examples (pass `-PuseLocalPlugin=true` to test against a local checkout).

The aggregate JSON has `workspaceName`, `projectCount`, `includedBuilds`, and `projects`; each project entry includes identity and paths, applied plugin IDs (`pluginIds`) and class names (`plugins`), extensions, declared dependencies, registered task metadata, and selected properties. Cross-included-build dependencies declared via `(group, name)` coordinates are automatically resolved as composite edges in `BuildReportIndex`.

Property values are limited by allowlisted keys and Gradle/Kotlin/Android property prefixes. Keys containing common credential markers are excluded, multiline values (`\n` or `\r`) are rejected before truncation, and core standard keys are retained first within the 40-property cap. Review reports before sharing and keep the HTTP server on loopback.

The standalone executable CLI JAR (`gradle-build-viewer-<version>-cli.jar`, built via `./gradlew :gradle-build-viewer:cliExecutableJar`) runs outside Gradle without `gradleApi()`. The Dokka HTML site is generated with `./gradlew :gradle-build-viewer:buildDocsSite` (or `mise run docs`) into `docs/api/`; the docs JAR is generated with `./gradlew :gradle-build-viewer:dokkaHtmlJar`.

# Package dev.fnc314.gradle.plugins.buildviewer.model

Serializable data models and `BuildReportIndex` for computing intra-build and cross-build composite dependency edges, filtering, and collapsible project trees.

# Package dev.fnc314.gradle.plugins.buildviewer.settings

Gradle `Settings` plugin capturing composite `includeBuild(...)` topology and optional root-inclusive project auto-application.

# Package dev.fnc314.gradle.plugins.buildviewer.project

Gradle `Project` and Root plugins for lazily emitting `project-report.json`, aggregating `workspace-report.json`, serving live reports over loopback HTTP, and launching the terminal viewer.

# Package dev.fnc314.gradle.plugins.buildviewer.client

HTTP and file client for loading `workspace-report.json` payloads.

# Package dev.fnc314.gradle.plugins.buildviewer.ui

Interactive Mordant split-pane terminal UI (`BuildViewerApp`, `BuildViewerRenderer`, `TerminalIoSession`, `InspectorTab`) for exploring builds, dependencies, plugin IDs, extensions, grouped tasks, and composite graphs.

# Package dev.fnc314.gradle.plugins.buildviewer.cli

Standalone Clikt CLI (`GradleBuildViewerCommand`) for launching the terminal viewer against a local file or loopback HTTP endpoint.
