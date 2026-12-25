# Module gradle-build-viewer

Gradle plugins for self-reporting, aggregating, and serving composite Gradle build metadata as JSON.

## Consumer guide

For source navigation, development workflows, and agent/contributor instructions, see the [repository guide](https://github.com/fnc314/gradle-build-viewer/blob/main/AGENTS.md). Plugin IDs and the report schema are defined in the Gradle plugin module and its [serializable models](https://github.com/fnc314/gradle-build-viewer/tree/main/gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer).

### Plugins and tasks

| Plugin ID | Task | Consumer result |
| --- | --- | --- |
| `dev.fnc314.gradle.plugins.build-viewer.settings` | No task; settings lifecycle callback. | Writes `build/reports/build-info/included-builds.json` with included-build names, workspace-relative directories, and root-invocable paths. `buildViewer { autoApply.set(true) }` optionally applies the project plugin to eligible projects. |
| `dev.fnc314.gradle.plugins.build-viewer.project` | `reportProjectBuildInfo` on each project where applied. | Writes that project's `build/reports/build-info/project-report.json` and publishes it as a `buildReportElements` outgoing artifact. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | `collectBuildReports` on the root project. | Resolves reports explicitly declared on the root `buildReport` configuration and writes `build/reports/build-info/workspace-report.json`. `-PbuildReportRoot=<prefix>` filters by workspace-relative project directory. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | `serveBuildReport` on the root project. | Depends on collection and serves JSON at `http://127.0.0.1:8787/api/build-report.json`; `GET /health` returns `ok`. Set `-PbuildReportPort=<port>` to change the port (`0` selects an ephemeral port). The service binds to loopback only. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | `viewBuildReport` on the root project. | Depends on collection and launches the interactive Vim-like terminal UI (or prints a concise summary with `-PbuildReportSummary=true`). Supports `-PbuildReportRoot=<prefix>` and `-PbuildReportProject=<query>`. |

Apply the settings and root plugins in the corresponding build files, apply the project plugin to projects to report, then add each desired artifact to `dependencies { buildReport(...) }` in the root build. Settings-plugin auto-application does not populate this configuration. See `samples/basic/` and `samples/composite-build/` in the repository for complete examples.

The aggregate JSON has `workspaceName`, `projectCount`, `includedBuilds`, and `projects`; each project entry includes identity and paths, plugins, extensions, declared dependencies, registered task metadata, and selected properties. See the model package below for the serialized field definitions. Dependency entries reflect direct declared dependencies by configuration, not a resolved transitive graph; task entries describe task metadata, not execution results.

Property values are limited by allowlisted keys and Gradle/Kotlin/Android property prefixes. Keys containing common credential markers are excluded, but this filter is not a guarantee that reports are free of sensitive information. Review reports before sharing and keep the HTTP server on loopback.

The Dokka HTML site is generated with `./gradlew :gradle-build-viewer:buildDocsSite` (or `mise run docs`) into `docs/api/`; the docs JAR is generated with `./gradlew :gradle-build-viewer:dokkaHtmlJar`.

# Package dev.fnc314.gradle.plugins.buildviewer.model

Serializable data models representing workspace build reports, included builds, projects, extensions, dependencies, and tasks.

# Package dev.fnc314.gradle.plugins.buildviewer.settings

Gradle `Settings` plugin capturing composite `includeBuild(...)` topology and optional project auto-application.

# Package dev.fnc314.gradle.plugins.buildviewer.project

Gradle `Project` and Root plugins for emitting `project-report.json`, aggregating `workspace-report.json`, serving reports over loopback HTTP, and launching the interactive terminal viewer.

# Package dev.fnc314.gradle.plugins.buildviewer.client

HTTP and file client for loading `workspace-report.json` payloads.

# Package dev.fnc314.gradle.plugins.buildviewer.ui

Interactive Mordant split-pane terminal UI (`BuildViewerApp`, `InspectorTab`) for exploring builds, dependencies, plugins, extensions, tasks, and graphs.

# Package dev.fnc314.gradle.plugins.buildviewer.cli

Standalone Clikt CLI (`GradleBuildViewerCommand`) for launching the terminal viewer against a local file or loopback HTTP endpoint.
