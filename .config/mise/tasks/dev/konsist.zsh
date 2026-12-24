#!/usr/bin/env zsh
#MISE description="Run Konsist standards and architecture tests (never cached)"
#MISE alias="konsist"
set -euo pipefail

cd "${MISE_PROJECT_ROOT}" || exit
./gradlew test --tests '*Konsist*' --rerun-tasks --no-build-cache "$@"
