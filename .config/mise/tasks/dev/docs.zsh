#!/usr/bin/env zsh
#MISE description="Generate Dokka HTML API documentation into docs/api/"
#MISE alias="docs"
set -euo pipefail

cd "${MISE_PROJECT_ROOT}" || exit
./gradlew buildDocsSite "$@"
