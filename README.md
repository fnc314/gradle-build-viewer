# gradle-build-viewer

[![CI](https://github.com/fnc314/gradle-build-viewer/actions/workflows/ci.yml/badge.svg)](https://github.com/fnc314/gradle-build-viewer/actions/workflows/ci.yml)
[![Gradle Plugin Portal](https://img.shields.io/gradle-plugin-portal/v/dev.fnc314.gradle.plugins.build-viewer.settings?label=Gradle%20Plugin%20Portal)](https://plugins.gradle.org/plugin/dev.fnc314.gradle.plugins.build-viewer.settings)
[![Docs](https://img.shields.io/badge/docs-gradle--build--viewer.fnc314.dev-blue)](https://gradle-build-viewer.fnc314.dev/)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE.md)

Gradle plugins and interactive terminal UI for **self-reporting**, **aggregating**, **serving**, and **exploring** composite Gradle build metadata (included builds, projects, plugins, extensions, dependencies, tasks, and safe properties) as structured JSON.

- **Coordinates**: `dev.fnc314.gradle.plugins:gradle-build-viewer:3.0.0`
- **Documentation & Dokka API Reference**: https://gradle-build-viewer.fnc314.dev/

## Plugins

| Plugin ID | Target | Purpose |
| :--- | :--- | :--- |
| `dev.fnc314.gradle.plugins.build-viewer.settings` | `Settings` | Captures `includeBuild(...)` topology into `build/reports/build-info/included-builds.json` and optionally auto-applies the project plugin (`buildViewer { autoApply.set(true) }`). |
| `dev.fnc314.gradle.plugins.build-viewer.project` | `Project` | Registers `:reportProjectBuildInfo` and exposes `project-report.json` via the `buildReportElements` outgoing configuration. |
| `dev.fnc314.gradle.plugins.build-viewer.root` | Root `Project` | Registers `:collectBuildReports` (aggregates `workspace-report.json`), `:serveBuildReport` (loopback HTTP server on `127.0.0.1`), and `:viewBuildReport` (interactive Vim-like terminal UI). |

## Terminal UI

![Gradle Build Viewer — Overview](docs/assets/tui-overview.svg)

![Gradle Build Viewer — Dependencies](docs/assets/tui-dependencies.svg)

## Quick Start

### 1. Apply the Settings Plugin (`settings.gradle.kts`)

```kotlin
plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.settings") version "3.0.0"
}

// Optional: auto-apply the project plugin to all projects (defaults to false for Isolated Projects compatibility)
buildViewer {
  autoApply.set(false)
}
```

### 2. Apply the Root & Project Plugins (`build.gradle.kts`)

```kotlin
// Root build.gradle.kts
plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.root") version "3.0.0"
}

dependencies {
  buildReport(project(":app"))
}
```

```kotlin
// Each participating project's build.gradle.kts
plugins {
  id("dev.fnc314.gradle.plugins.build-viewer.project") version "3.0.0"
}
```

### 3. Collect, Serve, or View the Build Report

```bash
# Generate build/reports/build-info/workspace-report.json
./gradlew :collectBuildReports

# Narrow to a workspace-relative directory prefix
./gradlew :collectBuildReports -PbuildReportRoot=frontend

# Serve workspace-report.json at http://127.0.0.1:8787/api/build-report.json
./gradlew :serveBuildReport -PbuildReportPort=8787

# Launch the interactive Vim-like terminal UI
./gradlew :viewBuildReport --console=plain

# Print a concise non-interactive summary
./gradlew :viewBuildReport -PbuildReportSummary=true
```

## Sample Builds

The standalone builds in `samples/` are configured to resolve the plugins from the Gradle Plugin Portal, pinned to the same version as the current `version/*` release tag. The matching plugin artifacts must be published to the Portal before these samples can run:

- `samples/basic` shows explicit application of the project and root plugins.
- `samples/composite-build` shows settings-plugin auto-application across projects and an included build.

Once the matching release is published, run a sample from the repository root with `./gradlew -p samples/basic collectBuildReports` or
`./gradlew -p samples/composite-build collectBuildReports`.

## Development

This repository uses [`mise`](https://mise.jdx.dev/) to manage JDK 27, Gradle 9.9.4, `arbitre`, `ktlint`, and task workflows:

```bash
mise run check     # Runs ./gradlew check validatePlugins detekt, Konsist, and Arbitre
mise run docs      # Generates Dokka HTML API docs into docs/api/
mise run release   # Updates project/plugin pins, commits, creates annotated tag version/X.Y.Z, and pushes
```

## License

MIT — see [LICENSE.md](LICENSE.md).
