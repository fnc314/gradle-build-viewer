#!/usr/bin/env zsh
#MISE description="Run full verification suite: Gradle check, samples, CLI jar, validatePlugins, Detekt, and Arbitre"
#MISE alias="check"
set -euo pipefail

cd "${MISE_PROJECT_ROOT}" || exit
./gradlew check validatePlugins detekt :gradle-build-viewer:cliExecutableJar
./gradlew -p samples/basic collectBuildReports -PuseLocalPlugin=true
./gradlew -p samples/composite-build collectBuildReports -PuseLocalPlugin=true
mise run arbitre
