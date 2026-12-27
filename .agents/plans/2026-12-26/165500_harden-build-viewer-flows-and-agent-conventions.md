# Implementation Plan: Harden Gradle Build Viewer Flows, Test Suite & Universal Agent/Plan Conventions

**Status:** Completed  
**Date:** 2026-12-26  
**Target:** repository-wide  
**Harness:** Antigravity  
**Model:** Gemini  
**Session:** 693bc6e6-7e5f-430f-ac5f-bee64f523af4  

---

## 1. Executive Summary & Goals

Harden `gradle-build-viewer` end-to-end while adopting `github.com/fnc314/ai-job-tracker` coding, verification, `.agents/plans/`, and universal agent-interface funnelling conventions:

1. **Universal Agent Funnelling & Plan Conventions**: Consolidate shared instructions in `AGENTS.md` and `.agents/`, funnel specialty tools (`CLAUDE.md`, `CODEX.md`, `GEMINI.md`, `OPENCODE.md`, and dot-directory pointers) back to them, isolate agent session state in `.gitignore`, and establish `.agents/plans/`.
2. **ABI Validation & Expanded Konsist**: Enable Kotlin 2.5 `abiValidation`, split uncached `konsistTest` from build-cached `test`, and expand `KonsistStandardsTest` (explicit visibility + KDoc across `src/main` and `src/test`, explicit return types on public functions, zero `@Suppress`, package/directory alignment, SAM `fun interface` + `operator fun invoke`, and strict layer boundaries).
3. **Plugin Lifecycle & Configuration Avoidance**: Eliminate `afterEvaluate` eager task realization in `ProjectBuildReportPlugin`, extract cached `pluginIds` from `META-INF/gradle-plugins/*.properties`, harden multiline property filtering, and make `BuildViewerSettingsPlugin` `autoApply` root-inclusive.
4. **Composite Identity & Cross-Build Dependency Graph**: Supply live `gradle.includedBuilds` topology as a clean-/CC-safe `@Input` to `CollectBuildReportsTask`, reconcile `IncludedBuild.name` vs `rootProject.name`, add root `buildViewer { collectAllSubprojects() }`, filter `includedBuilds` under `-PbuildReportRoot`, resolve cross-build GAV edges in `BuildReportIndex`, and memoize tree counts in `O(N)`.
5. **Live Server, Standalone CLI & Daemon-Safe TUI**: Serve `workspace-report.json` dynamically from disk in `ServeBuildReportTask`, support `-PbuildReportUrl` / `-PbuildReportOffline` / `-PbuildReportTty` in `ViewBuildReportTask`, package `gradle-build-viewer-<version>-cli.jar`, introduce `TerminalIoSession` (Mordant raw mode, `/dev/tty` fallback, headless summary fallback), inline `/` filter, right-pane scrolling, grouped tasks, composite graph edges, and resilient `r` reload.
6. **Samples, CI/Release Deduplication, Changelog & Docs**: Add `-PuseLocalPlugin=true` local substitution to samples, add CI concurrency/CLI/sample verification, reuse `pages.yml` from `release.yml`, attach `-cli.jar` to GitHub Releases, initialize `CHANGELOG.md`, update `release.zsh` to sync `docs/index.html` and `CHANGELOG.md`, and update `AGENTS.md`, `README.md`, `docs/module.md`, and `docs/index.html`.

## 2. Architecture & Design Principles

- **Single Canonical Source of Truth**: `AGENTS.md` and `.agents/` hold shared rules and plans; specialty agent files remain thin pointers.
- **Configuration Cache & Task Configuration Avoidance**: Register tasks lazily without capturing `Project` references in providers or realizing sibling tasks when reporting is not requested.
- **Strict Explicit API, Zero `@Suppress`, and Binary ABI Stability**: Preserve backwards compatibility for all serialized JSON models and public plugin APIs.
- **Empirical Real-Path Testing**: Cover defects with Gradle TestKit lifecycles, real loopback HTTP sockets, real samples, scripted TUI sessions, and Clikt command tests.

## 3. Proposed Changes & Implementation Steps

- [x] Step 0: Provision VM toolchain (`zsh`, `mise`, JDK 27, `arbitre`, `ktlint`, `zshellcheck`, `usage`).
- [x] Step 1: Mirror `.agents/plans/` and universal specialty-to-general agent funnelling; upgrade `AGENTS.md` and `.gitignore`.
- [x] Step 2: Enable Kotlin `abiValidation`, split uncached `konsistTest` from `test`, and expand `KonsistStandardsTest`.
- [x] Step 3: Fix `ProjectBuildReportPlugin` lazy capture, `pluginIds`, hardened property filtering, and root-inclusive `BuildViewerSettingsPlugin` `autoApply`.
- [x] Step 4: Fix composite identity reconciliation, clean-/CC-safe topology, root DSL helper, cross-build dependency graph, and `O(N)` tree counts.
- [x] Step 5: Fix live HTTP reload server, standalone `-cli.jar`, `TerminalIoSession`, scrollable grouped TUI, inline `/` filter, and resilient `r` reload.
- [x] Step 6: Update samples (`-PuseLocalPlugin=true`), CI/release workflows, `CHANGELOG.md`, `release.zsh`, `README.md`, `docs/module.md`, and `docs/index.html`.
- [x] Step 7: Expand TestKit, HTTP server, index/property filter, renderer, TUI session, and CLI tests.
- [x] Step 8: Run full verification gate, sync ABI dump and docs, clean sample build output, and mark plan `Completed`.

## 4. Verification Plan & Testing Checklist

- [x] `mise exec -- ./gradlew :gradle-build-viewer:updateKotlinAbi`
- [x] `mise exec -- ./gradlew check validatePlugins detekt :gradle-build-viewer:cliExecutableJar`
- [x] `mise exec -- ./gradlew -p samples/basic collectBuildReports viewBuildReport -PbuildReportSummary=true -PuseLocalPlugin=true`
- [x] `mise exec -- ./gradlew -p samples/composite-build collectBuildReports viewBuildReport -PbuildReportSummary=true -PuseLocalPlugin=true`
- [x] `mise exec -- ./gradlew -p samples/composite-build/included-build reportProjectBuildInfo -PuseLocalPlugin=true`
- [x] `mise exec -- java -jar gradle-build-viewer/build/libs/gradle-build-viewer-2.0.0-cli.jar --file samples/composite-build/build/reports/build-info/workspace-report.json --summary`
- [x] `mise exec -- mise run check`
- [x] `mise exec -- mise run docs`

## 5. Bookkeeping

- [x] Plan persisted at `.agents/plans/2026-12-26/165500_harden-build-viewer-flows-and-agent-conventions.md`
- [x] Registry `.agents/plans/README.md` row added / status synchronized
- [x] Conversation artifact copy exposed via `/artifact`
- [x] All verification gates passing and status updated to `Completed`
