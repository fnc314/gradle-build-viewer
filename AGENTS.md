# Agent and contributor guide

This repository builds and publishes Kotlin/JVM Gradle plugins and an interactive terminal UI that capture, aggregate, serve, and explore Gradle project metadata. Use this file as the repository map and working guide; when implementation details change, the source code and tests are authoritative. The consumer-facing task and output summary is also included in [the Dokka module documentation](docs/module.md).

## Agent Interface & Plan Architecture

This repository funnels all specialty agent interfaces back to `AGENTS.md` and `.agents/`:

- **Canonical instructions & resources**: `AGENTS.md` and [`.agents/README.md`](.agents/README.md).
- **Thin specialty pointers**: Root `CLAUDE.md`, `CODEX.md`, `GEMINI.md`, and `OPENCODE.md`, plus dot-directory pointers (`.claude/CLAUDE.md`, `.claude/agents/README.md`, `.gemini/GEMINI.md`, `.junie/AGENTS.md`, `.opencode/OPENCODE.md`, `.qwen/QWEN.md`). Never duplicate instructions, workflows, or plans into specialty directories.
- **Canonical plans**: All architecture, design, implementation, and migration plans live in [`.agents/plans/`](.agents/plans/README.md) under `YYYY-MM-DD/HHMMSS_<plan-name>.md`, started from [`.agents/plans/TEMPLATE.md`](.agents/plans/TEMPLATE.md), and synchronized in [`.agents/plans/README.md`](.agents/plans/README.md).

## Repository map

| Path | Purpose |
| --- | --- |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/settings/BuildViewerSettingsPlugin.kt` | Settings plugin, `buildViewer` DSL (`autoApply`, `includeRootProject`), included-build topology extraction/output, and optional project-plugin auto-application. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/project/ProjectBuildReportPlugin.kt` | Project reporting task (lazy configuration avoidance), cached plugin ID resolution, hardened property filtering, and producer/consumer Gradle configurations. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/project/RootBuildReportPlugin.kt` | Root `buildViewer` DSL (`collectAllSubprojects()`), clean-/CC-safe topology reconciliation, `collectBuildReports`, live-reload `serveBuildReport`, and `viewBuildReport`. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/model/BuildViewerModels.kt` | Serializable JSON report schema (`WorkspaceBuildReport`, `IncludedBuildInfo`, `ProjectBuildReport`, `ReportedExtension`, `ReportedDependency`, `ReportedTask`). |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/model/BuildReportIndex.kt` | Analytical index computing intra-build and cross-included-build composite dependency edges, directory fallback lookup, filtering, and `O(N)` collapsible tree rows. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/client/BuildReportClient.kt` | HTTP and local-file client for loading `workspace-report.json`. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/cli/GradleBuildViewerCommand.kt` | Standalone Clikt CLI (`--url`, `--file`, `--project`, `--root`, `--summary`). |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/cli/Main.kt` | Executable entrypoint for `gradle-build-viewer-<version>-cli.jar`. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/ui/TerminalIoSession.kt` | Terminal I/O abstraction with Mordant raw-mode input, `/dev/tty` fallback, and key parsing (`ViewerKey`, `BuildReportReloader`). |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/ui/BuildViewerApp.kt` | Interactive Vim-like terminal viewer loop, inline `/` filter mode, inspector scrolling, and resilient reload. |
| `gradle-build-viewer/src/main/kotlin/dev/fnc314/gradle/plugins/buildviewer/ui/BuildViewerRenderer.kt` | Full-screen Mordant split-pane widget renderer with grouped tasks, composite edges, and scroll indicators. |
| `gradle-build-viewer/src/test/` | Gradle TestKit functional coverage, HTTP server integration tests, model/index/filter unit tests, TUI/renderer/CLI tests, and Konsist architecture checks. |
| `gradle-build-viewer/api/gradle-build-viewer.api` | Kotlin binary ABI validation reference dump checked by `checkKotlinAbi`. |
| `gradle-build-viewer/build.gradle.kts` | Plugin IDs, `cliExecutableJar` packaging, uncached `konsistTest` task, ABI validation, publication setup, and module dependencies. |
| `build-logic/` and `gradle/libs.versions.toml` | Convention plugins and shared version catalog; `build-logic` imports the catalog and the published plugin gets its release version from `versions.project`. |
| `samples/basic/` and `samples/composite-build/` | Executable examples of explicit plugin application and included-build reporting (support `-PuseLocalPlugin=true` for local testing). |
| `README.md` | Project overview, installation examples, quick start, and standalone CLI usage. |
| `CHANGELOG.md` | Release history organized by `## version/X.Y.Z (YYYY-MM-DD)` sections (max 20 commit bullets per release). |
| `docs/module.md` and `docs/index.html` | Dokka module include and GitHub Pages landing site. |
| `.config/mise/tasks/` | Developer commands, including verification, docs generation, and release automation. |

## Coding Style & Architecture Standards (MANDATORY)

- **Explicit Visibility**: Every Kotlin declaration (`class`, `interface`, `object`, `fun`, `val`/`var`) across both `src/main` and `src/test` must declare an explicit visibility modifier (`public`, `internal`, `protected`, or `private`), excluding `override` declarations and interface members.
- **KDoc for Non-Private Declarations**: Every declaration more visible than `private` across both `src/main` and `src/test` (excluding `override`) must have descriptive KDoc documentation.
- **Explicit Return Types & Zero `@Suppress`**: Public production functions declare explicit return types (`Unit`-returning functions use block bodies without `: Unit` to satisfy both `explicitApi()` and Detekt `NoUnitReturn`). Fix root causes rather than adding `@Suppress` or `@file:Suppress`.
- **Single Abstract Method (SAM) Convention**: Non-sealed single-abstract-method interfaces must be declared as `fun interface` with `operator fun invoke(...)`.
- **Formatting**: Two-space indentation and 140-column max line length per `.editorconfig`.
- **Package Boundaries**: Enforced continuously by `KonsistStandardsTest` (`model` is pure; `client`, `ui`, and `cli` have no `org.gradle.*` dependency; `settings` and `project` remain isolated from `cli`).
- **Binary ABI Validation**: Update `gradle-build-viewer/api/gradle-build-viewer.api` with `./gradlew :gradle-build-viewer:updateKotlinAbi` on intentional public API changes.
- **Static Analysis & Verification**: Detekt (`config/detekt/detekt-*.yml`), uncached `konsistTest`, `validatePlugins`, `checkKotlinAbi`, and Arbitre run via `mise run check`.

## Plugin IDs and how reports flow

The plugin declarations in `gradle-build-viewer/build.gradle.kts` define the published IDs:

| Plugin ID | Apply to | Function |
| --- | --- | --- |
| `dev.fnc314.gradle.plugins.build-viewer.settings` | `settings.gradle.kts` | Writes composite-build topology and provides `buildViewer { autoApply.set(true); includeRootProject.set(true) }`. `autoApply` defaults to `false` for Isolated Projects compatibility. |
| `dev.fnc314.gradle.plugins.build-viewer.project` | A project `build.gradle.kts` | Registers that project's lazy report task and exposes its JSON as an outgoing Gradle artifact. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | The collecting build's root `build.gradle.kts` | Creates the resolvable `buildReport` configuration, `buildViewer { collectAllSubprojects() }` DSL, aggregation task, live loopback server, and terminal viewer task. |

For collection, add the projects or included-build modules to the root `buildReport` configuration with `dependencies { buildReport(...) }` (or call `buildViewer.collectAllSubprojects()` for subprojects of the root build).

### Plugin task catalog

| Task | Plugin / availability | Result |
| --- | --- | --- |
| `reportProjectBuildInfo` | Project plugin; available on each project where that plugin is applied. | Writes `build/reports/build-info/project-report.json` under that project's build directory and publishes it on `buildReportElements`. Lazily configured to preserve Task Configuration Avoidance. |
| `collectBuildReports` | Root plugin; registered on the root project. | Resolves artifacts declared on `buildReport`, reconciles included-build identities/paths from live `gradle.includedBuilds` topology (with `included-builds.json` fallback), and writes `build/reports/build-info/workspace-report.json`. `-PbuildReportRoot=<prefix>` filters both projects and `includedBuilds`. |
| `serveBuildReport` | Root plugin; registered on the root project and depends on `collectBuildReports`. | Serves `workspace-report.json` dynamically from disk on every `GET`/`HEAD` request at `http://127.0.0.1:<port>/api/build-report.json`, discovery JSON at `/`, and `ok` at `/health` (default port `8787`, `-PbuildReportPort=<port>`, `0` ephemeral). Binds only to loopback. |
| `viewBuildReport` | Root plugin; registered on the root project. | Launches the interactive Vim-like terminal UI (or prints a summary with `-PbuildReportSummary=true`, or falls back cleanly to summary in headless daemons). Supports `-PbuildReportRoot=<prefix>`, `-PbuildReportProject=<query>`, `-PbuildReportUrl=<http-url>`, `-PbuildReportOffline=true`, and `-PbuildReportTty=<path>`. |

### Consumer output catalog

| Output | Contents / consumer path |
| --- | --- |
| `included-builds.json` | List of included-build `name`, workspace-relative `dir`, and root-invocable `officialPath` values (written by settings plugin using `layout.buildDirectory`; root collection also reads live `gradle.includedBuilds`). |
| `project-report.json` | One project's identity and paths, applied plugin IDs (`pluginIds`) and class names (`plugins`), extension names/types, declared dependencies, registered task metadata, and selected Gradle properties. |
| `workspace-report.json` | `workspaceName`, `projectCount`, `includedBuilds`, and `projects`; stable JSON intended for downstream viewers and tools. |
| `gradle-build-viewer-<version>-cli.jar` | Self-contained executable CLI JAR (`Main-Class: dev.fnc314.gradle.plugins.buildviewer.cli.MainKt`) without `gradleApi()`. |
| `GET /` | Discovery JSON (`{"status":"ok","endpoints":["/api/build-report.json","/health"]}`). |
| `GET /api/build-report.json` | Fresh bytes of `workspace-report.json` read on demand (`Cache-Control: no-store`; `HEAD` returns empty body; other methods return `405`). |
| `GET /health` | Plain-text `ok` response from the local server. |

Properties are limited to selected standard keys and `org.gradle.*`, `kotlin.*`, and `android.*` keys. Keys containing `token`, `secret`, `password`, `key`, `auth`, `credential`, or `signing` are excluded; multiline values (`\n` or `\r`) are rejected before truncation; values over 160 characters are truncated; core standard keys are retained first within the 40-property limit. Review report contents before sharing them, and do not expose the HTTP server beyond loopback.

## Build, test, and documentation commands

Use the checked-in wrapper, `mise`, and version catalog (Gradle `9.9.4`, JDK `27`, Kotlin `2.5.0`).

| Command | Purpose |
| --- | --- |
| `./gradlew :gradle-build-viewer:tasks --all` | Inspect tasks available in the plugin module. |
| `./gradlew :gradle-build-viewer:test` | Run cached unit, server, CLI, renderer, and TestKit functional tests. |
| `./gradlew :gradle-build-viewer:konsistTest` | Run uncached Konsist architectural and standards checks. |
| `./gradlew :gradle-build-viewer:updateKotlinAbi` | Update binary ABI dump after intentional public API changes. |
| `./gradlew :gradle-build-viewer:cliExecutableJar` | Build the standalone executable `-cli.jar`. |
| `./gradlew check validatePlugins detekt` | Run tests, uncached Konsist, ABI check, plugin validation, and Detekt. |
| `mise run check` | Run full verification suite (Gradle checks, samples with `-PuseLocalPlugin=true`, and Arbitre). |
| `mise run docs` | Run `buildDocsSite`; generates Dokka HTML and syncs it to `docs/api/`. |
| `./gradlew -p samples/basic collectBuildReports -PuseLocalPlugin=true` | Exercise the explicit-plugin sample against the local build. |
| `./gradlew -p samples/composite-build collectBuildReports -PuseLocalPlugin=true` | Exercise settings auto-application and included-build reporting against the local build. |

`docs/api/` is generated and ignored. Change `docs/module.md`, then regenerate the site; do not hand-edit generated files.

## Release & Changelog Protocol

- `CHANGELOG.md` is organized by `## version/X.Y.Z (YYYY-MM-DD)` sections (newest first), listing non-merge commit subjects truncated at 20 bullets per release with an overflow summary bullet on the 21st line (`- *...and <N> additional commits omitted*`).
- `mise run release` updates `gradle/libs.versions.toml`, `gradle.properties`, `mise.toml`, `README.md`, `docs/index.html`, `samples/**/settings.gradle.kts`, and `CHANGELOG.md`, then creates a commit and annotated `version/X.Y.Z` tag (pushing by default unless `--no-push`). Do not run release automation without explicit authorization.

## Workload Effort & Cost Routing

Route autonomous work and subagents to the most cost-efficient model tier for the workload:

| Effort Tier | Workloads |
| :--- | :--- |
| **High / Complex** | Architecture design, Gradle lifecycle/CC/IP debugging, ABI-sensitive refactors, multi-module plans |
| **Medium / Standard** | Feature implementation, TestKit/integration test authoring, CI/release workflow updates, documentation |
| **Low / Fast / High-Volume** | Formatting, static-analysis lookups, quick file searches, log inspection |