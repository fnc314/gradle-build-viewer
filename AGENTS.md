# Agent and contributor guide

This repository builds and publishes Kotlin/JVM Gradle plugins that capture, aggregate, and serve Gradle project metadata. Use this file as the repository map and working guide; when implementation details change, the source code and tests are authoritative. The consumer-facing task and output summary is also included in [the Dokka module documentation](docs/module.md).

## Repository map

| Path | Purpose |
| --- | --- |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/settings/BuildViewerSettingsPlugin.kt` | Settings plugin, `buildViewer` DSL, included-build topology output, and optional project-plugin auto-application. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/project/ProjectBuildReportPlugin.kt` | Project reporting task, report collection logic, property filtering, and the producer/consumer Gradle configurations. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/project/RootBuildReportPlugin.kt` | Root aggregation and loopback HTTP server tasks. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/model/BuildViewerModels.kt` | Serializable JSON report schema. |
| `gradle-build-viewer/src/test/` | Gradle TestKit functional coverage, model tests, and architecture checks. |
| `gradle-build-viewer/build.gradle.kts` | Plugin IDs, implementation classes, publication setup, and module dependencies. |
| `build-logic/` and `gradle/libs.versions.toml` | Convention plugins and a shared version catalog; `build-logic` imports the catalog and the published plugin gets its release version from `versions.project`. |
| `samples/basic/` and `samples/composite-build/` | Executable examples of explicit plugin application and included-build reporting. |
| `README.md` | Project overview, installation examples, and quick start. Check the version catalog and plugin declarations before copying version numbers from examples. |
| `docs/module.md` | Dokka module include: public consumer guidance and package descriptions. |
| `.config/mise/tasks/` | Developer commands, including verification, docs generation, and release automation. |

## Plugin IDs and how reports flow

The plugin declarations in `gradle-build-viewer/build.gradle.kts` define the published IDs:

| Plugin ID | Apply to | Function |
| --- | --- | --- |
| `dev.fnc314.gradle.plugins.build-viewer.settings` | `settings.gradle.kts` | Writes composite-build topology and provides `buildViewer { autoApply.set(true) }`. Auto-application defaults to `false`; explicitly apply the project plugin where reports are required. |
| `dev.fnc314.gradle.plugins.build-viewer.project` | A project `build.gradle.kts` | Registers that project's report task and exposes its JSON as an outgoing Gradle artifact. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | The collecting build's root `build.gradle.kts` | Creates the resolvable `buildReport` configuration, aggregates declared report artifacts, and provides the local server task. |

For collection, add the projects or included-build modules to the root `buildReport` configuration with `dependencies { buildReport(...) }`. Applying the settings plugin does not automatically add every report artifact to that configuration. See the `dependencies` blocks in both sample root builds for project and included-build examples.

### Plugin task catalog

These are tasks registered by the plugins. A task registered on a project can be invoked with its Gradle path, such as `:app:reportProjectBuildInfo`.

| Task | Plugin / availability | Result |
| --- | --- | --- |
| `reportProjectBuildInfo` | Project plugin; available on each project where that plugin is applied. | Writes `build/reports/build-info/project-report.json` under that project's build directory. The same file is published on the consumable `buildReportElements` configuration, built by this task. |
| `collectBuildReports` | Root plugin; registered on the root project. | Resolves artifacts declared on `buildReport`, merges the project reports and optional settings-plugin topology into `build/reports/build-info/workspace-report.json`. `-PbuildReportRoot=<prefix>` filters projects by workspace-relative project directory; empty or `.` includes all resolved reports. |
| `serveBuildReport` | Root plugin; registered on the root project and depends on `collectBuildReports`. | Does not create another file. Serves the collected JSON at `http://127.0.0.1:<port>/api/build-report.json`, and `ok` at `/health`, until interrupted. The default port is `8787`; set `-PbuildReportPort=<port>` to change it (`0` selects an ephemeral port). It binds only to loopback. |

The settings plugin registers no task. When applied, it writes `build/reports/build-info/included-builds.json` under that Gradle build's root project directory; if this file is absent, aggregation produces an empty `includedBuilds` list. The root plugin's `buildReport` configuration is resolvable, while each project's `buildReportElements` configuration is consumable; these configurations are variants, not tasks.

### Consumer output catalog

| Output | Contents / consumer path |
| --- | --- |
| `included-builds.json` | List of included-build `name`, workspace-relative `dir`, and root-invocable `officialPath` values. |
| `project-report.json` | One project's identity and paths, applied plugin class names, extension names/types, declared dependencies, registered task metadata, and selected Gradle properties. Consumers can resolve the artifact through `buildReportElements` and its report attribute; the root plugin uses the matching variant through `buildReport`. |
| `workspace-report.json` | `workspaceName`, `projectCount`, `includedBuilds`, and `projects`; stable JSON intended for downstream viewers and tools. |
| `GET /api/build-report.json` | The bytes of the latest `workspace-report.json` on the local server. |
| `GET /health` | Plain-text `ok` response from the local server. |

The Kotlin serialization models in `BuildViewerModels.kt` define the JSON field names and types. Project dependencies are reported as direct declared dependencies by configuration, not as a resolved transitive graph. Task entries describe registered task names, groups, descriptions, and simple type names; they do not represent task execution results.

Properties are deliberately limited to selected standard keys and `org.gradle.*`, `kotlin.*`, and `android.*` keys. Keys containing `token`, `secret`, `password`, `key`, `auth`, `credential`, or `signing` are excluded; values over 160 characters are truncated, multiline values are omitted, and at most 40 properties are retained. This is a conservative filter, not a guarantee that reports contain no sensitive data. Review report contents before sharing them, and do not expose the HTTP server beyond loopback.

## Build, test, and documentation commands

Use the checked-in wrapper and version catalog. The current wrapper distribution is Gradle `9.9.4`; the catalog configures JDK `27` and Kotlin `2.5.0`.

| Command | Purpose |
| --- | --- |
| `./gradlew :gradle-build-viewer:tasks --all` | Inspect tasks available in the plugin module. |
| `./gradlew :gradle-build-viewer:test` | Run module unit and functional tests. |
| `./gradlew check validatePlugins detekt` | Run Gradle verification and static analysis. |
| `mise run check` | Run the repository check workflow, including Gradle checks, Konsist, and Arbitre. |
| `mise run docs` | Run `buildDocsSite`; generates Dokka HTML and syncs it to `docs/api/`. |
| `./gradlew :gradle-build-viewer:dokkaHtmlJar` | Package Dokka HTML into the module's documentation JAR. |
| `./gradlew -p samples/basic collectBuildReports` | Exercise the explicit-plugin sample. |
| `./gradlew -p samples/composite-build collectBuildReports` | Exercise settings auto-application and an included build. |

The sample builds resolve the release version from the Gradle Plugin Portal; run them after that version has been published. The mise release task updates version references and creates a Git commit/tag but does not publish plugin artifacts.

`docs/api/` is generated and ignored. Change `docs/module.md`, then regenerate the site; do not hand-edit generated files. When changing plugin tasks, report outputs, or schema, update the source/API docs and relevant tests/samples together. Use Gradle TestKit functional tests for plugin behavior and model tests for serialization contracts.

The `mise run release` workflow keeps the shared project-version metadata, sample plugin pins, and README installation examples aligned with the next `version/*` tag, then creates a commit and annotated tag; it pushes by default unless `--no-push` is specified. Toolchain and dependency versions in the catalog and `mise.toml` are independently versioned and are not release-version fields. Plugin publication is a separate step. Do not run release automation without explicit authorization.