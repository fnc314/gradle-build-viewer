# Junie

Shared agent instructions are in `.agents/` and `AGENTS.md`:

- `.agents/README.md` — index and rules
- `.agents/plans/` — canonical plan storage and registry
- `AGENTS.md` — repository map, task catalog, coding standards, and verification commands

## Interface Execution Rule

Always use the canonical `mise` tasks and Gradle wrapper:

- Full check suite: `mise run check`
- Static analysis: `mise run detekt`
- Architecture & standards: `mise run konsist`
- Workflow lint: `mise run arbitre`
- Docs generation: `mise run docs`
- Gradle tasks: `./gradlew ...`

Do not mirror instructions, workflows, or plans into `.junie/`. Edit the source in `AGENTS.md` / `.agents/` and leave this pointer in place.

## Plan Management Rule (MANDATORY)

All architecture, design, implementation, and migration plans **MUST** live in `.agents/plans/` following the invariants in [`.agents/plans/README.md`](../.agents/plans/README.md).

- **Never create or store plans or duplicate plan copies in `.junie/plans/`**. `.junie/` is strictly for Junie configuration, not plan storage.
- Plans must use the `YYYY-MM-DD/HHMMSS_<plan-name>.md` filename hierarchy.
- Every plan must start from [`.agents/plans/TEMPLATE.md`](../.agents/plans/TEMPLATE.md).
- Register every plan in `.agents/plans/README.md` with matching status and scope.

This rule is non-negotiable. No exceptions.
