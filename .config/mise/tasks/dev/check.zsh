#!/usr/bin/env zsh
#MISE description="Run full verification suite: Gradle check, validatePlugins, Detekt, Konsist, and Arbitre"
#MISE alias="check"
set -euo pipefail

cd "${MISE_PROJECT_ROOT}" || exit
./gradlew check validatePlugins detekt
mise run konsist
mise run arbitre
