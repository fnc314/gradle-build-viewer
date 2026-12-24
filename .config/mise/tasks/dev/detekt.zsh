#!/usr/bin/env zsh
#MISE description="Run Detekt static analysis"
#MISE alias="detekt"
set -euo pipefail

cd "${MISE_PROJECT_ROOT}" || exit
./gradlew detekt "$@"
