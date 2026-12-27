# Shared Agent Resources

`.agents/` is this repository's canonical home for shared, portable agent resources. It is a repository convention, not a universal configuration directory understood by every agent client. Keep runtime settings, caches, and credentials in the client-specific locations (gitignored by `.gitignore`), and do not assume a client discovers nested files under `.agents/` automatically.

## Layout

- `.agents/plans/` — canonical location for architecture, design, implementation, and migration plans (see [`.agents/plans/README.md`](./plans/README.md) and [`.agents/plans/TEMPLATE.md`](./plans/TEMPLATE.md)).

## Rules for Agents

1. Read [`AGENTS.md`](../AGENTS.md) first for repository architecture, task catalog, coding standards, and verification commands.
2. Do not create agent-specific copies of instructions, workflows, or plans. Edit `AGENTS.md` or `.agents/` and leave thin pointers in specialty agent directories.
3. Each specialty agent directory owns only its single `<AGENT>.md` pointer file (plus `.claude/agents/README.md` relocation notice).
4. Run verification, documentation, and release workflows through the canonical `mise` tasks (`mise run check`, `mise run detekt`, `mise run konsist`, `mise run arbitre`, `mise run docs`) and `./gradlew`.
5. Persist every plan strictly under `.agents/plans/YYYY-MM-DD/HHMMSS_<plan-name>.md` and keep its row in `.agents/plans/README.md` synchronized.
