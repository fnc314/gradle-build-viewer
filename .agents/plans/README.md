# Repository Architectural Plans

This directory holds architecture, system design, implementation, and migration plans for `gradle-build-viewer`.

---

## Plan Invariants (MANDATORY)

Every plan created by any agent must strictly adhere to these rules:

1. **Target-Derived Location**: All plans for this repository live in `.agents/plans/` (never in `.claude/`, `.gemini/`, `.junie/plans/`, `.opencode/`, or `.qwen/`).
2. **Date Subdirectory**: Plans must be saved in a `YYYY-MM-DD/` folder matching the creation date.
3. **24-Hour Timestamp Prefix**: Filenames must be formatted as `HHMMSS_<plan-name>.md` using a 24-hour clock (`00`-`23` for `HH`) and lowercase kebab-case `<plan-name>`.
4. **Registry Synchronization**: Register every plan in the table below with its relative path (`./YYYY-MM-DD/HHMMSS_<plan-name>.md`), status, and scope. The plan's `**Status:**` line and registry row MUST match.
5. **Mandatory Opening Frontmatter**: Start every plan from [`TEMPLATE.md`](./TEMPLATE.md) (`Status`, `Date`, `Target`, `Harness`, `Model`, `Session` block with two trailing spaces per line).

---

## Plans Registry

| Plan | Status | Scope |
| :--- | :--- | :--- |
| [`165500_harden-build-viewer-flows-and-agent-conventions.md`](./2026-12-26/165500_harden-build-viewer-flows-and-agent-conventions.md) | Completed | Harden plugin lifecycle, configuration avoidance, composite build identity, cross-build dependency graph, live HTTP server, standalone CLI JAR, daemon-safe TUI, ABI/Konsist guardrails, samples, CI/release workflows, docs, and universal agent/plan conventions |
