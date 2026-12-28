# gradle-build-viewer

[![CI](https://github.com/fnc314/gradle-build-viewer/actions/workflows/ci.yml/badge.svg)](https://github.com/fnc314/gradle-build-viewer/actions/workflows/ci.yml)
[![Gradle Plugin Portal](https://img.shields.io/gradle-plugin-portal/v/dev.fnc314.gradle.plugins.build-viewer.settings?label=Gradle%20Plugin%20Portal)](https://plugins.gradle.org/plugin/dev.fnc314.gradle.plugins.build-viewer.settings)
[![Docs](https://img.shields.io/badge/docs-gradle--build--viewer.fnc314.dev-blue)](https://gradle-build-viewer.fnc314.dev/)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE.md)

Gradle plugins, standalone CLI, and interactive terminal UI for **self-reporting**, **aggregating**, **serving**, and **exploring** composite Gradle build metadata (included builds, projects, plugin IDs, extensions, intra-build and composite dependencies, grouped tasks, and safe properties) as structured JSON.

- **Coordinates**: `dev.fnc314.gradle.plugins:gradle-build-viewer:3.2.0`
- **Documentation & Dokka API Reference**: https://gradle-build-viewer.fnc314.dev/

## Plugins

| Plugin ID | Target | Purpose |
| :--- | :--- | :--- |
| `dev.fnc314.gradle.plugins.build-viewer.settings` | `Settings` | Captures `includeBuild(...)` topology into `build/reports/build-info/included-builds.json` and optionally auto-applies the project plugin (`buildViewer { autoApply.set(true); includeRootProject.set(true) }`). |
| `dev.fnc314.gradle.plugins.build-viewer.project` | `Project` | Lazily registers `:reportProjectBuildInfo` and exposes `project-report.json` via the `buildReportElements` outgoing configuration. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | Root `Project` | Adds `buildViewer { collectAllSubprojects() }`, `:collectBuildReports` (aggregates `workspace-report.json` with live topology), `:serveBuildReport` (live-reloading loopback HTTP server on `127.0.0.1`), and `:viewBuildReport` (interactive Vim-like terminal UI). |

## Terminal UI

![Gradle Build Viewer — Overview](docs/assets/tui-overview.svg)

![Gradle Build Viewer — Dependencies](docs/assets/tui-dependencies.svg)

## Quick Start

### 1. Apply the Settings Plugin (`settings.gradle.kts`)

```kotlin
plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.settings") version "3.2.0"
}

// Optional: auto-apply the project plugin to all projects (defaults to false for Isolated Projects compatibility)
buildViewer {
  autoApply.set(false)
  includeRootProject.set(true)
}
```

### 2. Apply the Root & Project Plugins (`build.gradle.kts`)

```kotlin
// Root build.gradle.kts
plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.root") version "3.2.0"
}

dependencies {
  buildReport(project(":app"))
}
```

```kotlin
// Each participating project's build.gradle.kts
plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.project") version "3.2.0"
}
```

### 3. Collect, Serve, or View the Build Report

```bash
# Generate build/reports/build-info/workspace-report.json
./gradlew :collectBuildReports

# Narrow to a workspace-relative directory prefix (filters both projects and includedBuilds)
./gradlew :collectBuildReports -PbuildReportRoot=frontend

# Serve workspace-report.json live at http://127.0.0.1:8787/api/build-report.json
./gradlew :serveBuildReport -PbuildReportPort=8787

# Launch the interactive Vim-like terminal UI
./gradlew :viewBuildReport --no-daemon --console=plain

# Attach to a running loopback server or open a cached report offline
./gradlew :viewBuildReport -PbuildReportUrl=http://127.0.0.1:8787/api/build-report.json --no-daemon --console=plain
./gradlew :viewBuildReport -PbuildReportOffline=true -PbuildReportSummary=true

# Print a concise non-interactive summary
./gradlew :viewBuildReport -PbuildReportSummary=true

# Run the standalone executable CLI JAR outside Gradle
java -jar gradle-build-viewer/build/libs/gradle-build-viewer-3.2.0-cli.jar --url http://127.0.0.1:8787/api/build-report.json
java -jar gradle-build-viewer/build/libs/gradle-build-viewer-3.2.0-cli.jar --file build/reports/build-info/workspace-report.json --summary
```

## Sample Builds

The standalone builds in `samples/` resolve the plugins from the Gradle Plugin Portal by default, pinned to the current `version/*` release tag. Pass `-PuseLocalPlugin=true` to test against the local repository checkout before publishing:

- `samples/basic` shows explicit application of the project and root plugins.
- `samples/composite-build` shows settings-plugin auto-application across projects and an included build with a cross-build dependency.

```bash
./gradlew -p samples/basic collectBuildReports -PuseLocalPlugin=true
./gradlew -p samples/composite-build collectBuildReports -PuseLocalPlugin=true
```

## Development

This repository uses [`mise`](https://mise.jdx.dev/) to manage JDK 26, Gradle 9.9.4, `arbitre`, `ktlint`, `zshellcheck`, and task workflows:

```bash
mise run check     # Runs ./gradlew check validatePlugins detekt :gradle-build-viewer:cliExecutableJar, samples, and Arbitre
mise run konsist   # Runs uncached Konsist standards and architecture checks
mise run docs      # Generates Dokka HTML API docs into docs/api/
mise run release   # Updates project/plugin pins, docs/index.html, CHANGELOG.md, commits, tags version/X.Y.Z, and pushes
```

## License

MIT — see [LICENSE.md](LICENSE.md).
