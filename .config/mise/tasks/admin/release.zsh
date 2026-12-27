#!/usr/bin/env zsh
#MISE description="Bump project/plugin versions in shared metadata, samples, README, docs/index.html, and CHANGELOG.md; create git tag (version/X.Y.Z), and push by default"
#MISE alias="release"
#USAGE arg "[version]" help="Semantic version (e.g. 1.0.0) or bump level (patch, minor, major)"
#USAGE flag "--patch" help="Bump patch version (X.Y.(Z+1))"
#USAGE flag "--minor" help="Bump minor version (X.(Y+1).0)"
#USAGE flag "--major" help="Bump major version ((X+1).0.0)"
#USAGE flag "-n --no-push" help="Skip push, creating commit and tag locally only"
#USAGE flag "--suppress-auto-push" help="Alias to skip push, creating commit and tag locally only"
#USAGE flag "--commit-only" help="Alias to skip push, creating commit and tag locally only"

set -euo pipefail

cd "${MISE_PROJECT_ROOT}" || exit

TOML_FILE="gradle/libs.versions.toml"
PROPERTIES_FILE="gradle.properties"
MISE_FILE="mise.toml"
README_FILE="README.md"
DOCS_INDEX_FILE="docs/index.html"
CHANGELOG_FILE="CHANGELOG.md"
PLUGIN_BUILD_FILE="gradle-build-viewer/build.gradle.kts"
BUILD_LOGIC_SETTINGS_FILE="build-logic/settings.gradle.kts"
SAMPLE_SETTINGS_FILES=(samples/**/settings.gradle.kts(N))
MAX_CHANGELOG_COMMITS=20
VERSION=""
BUMP_KIND=""
NO_PUSH=false

set_bump_kind() {
  local kind="$1"
  if [[ -n "$VERSION" || ( -n "$BUMP_KIND" && "$BUMP_KIND" != "$kind" ) ]]; then
    print -r -- "❌ Error: Conflicting version/bump arguments provided." >&2
    exit 1
  fi
  BUMP_KIND="$kind"
}

for arg in "$@"; do
  case "$arg" in
    -n|--no-push|--suppress-auto-push|--commit-only)
      NO_PUSH=true
      ;;
    -p|--push)
      # Retained for backwards compatibility; push is now the default
      ;;
    --patch)
      set_bump_kind "patch"
      ;;
    --minor)
      set_bump_kind "minor"
      ;;
    --major)
      set_bump_kind "major"
      ;;
    -*)
      ;;
    *)
      case "${arg:l}" in
        patch|minor|major)
          set_bump_kind "${arg:l}"
          ;;
        *)
          if [[ -n "$BUMP_KIND" || ( -n "$VERSION" && "$VERSION" != "$arg" ) ]]; then
            print -r -- "❌ Error: Conflicting version/bump arguments provided." >&2
            exit 1
          fi
          VERSION="$arg"
          ;;
      esac
      ;;
  esac
done

CURRENT_VERSION="$(sed -n -E 's/^[[:space:]]*project[[:space:]]*=[[:space:]]*"([^"]+)"/\1/p' "$TOML_FILE" | head -n 1)"
PREV_GIT_TAG="$(git tag --no-column -l "version/*" | sort -V | tail -n 1)"
LATEST_GIT_TAG="${PREV_GIT_TAG#version/}"
if [[ -n "$LATEST_GIT_TAG" && -n "$CURRENT_VERSION" && "$LATEST_GIT_TAG" != "$CURRENT_VERSION" ]]; then
  print -r -- "❌ Error: Project version '$CURRENT_VERSION' does not match latest release tag 'version/$LATEST_GIT_TAG'." >&2
  exit 1
fi
BASE_VERSION="${CURRENT_VERSION:-$LATEST_GIT_TAG}"

NEXT_PATCH=""
NEXT_MINOR=""
NEXT_MAJOR=""
if [[ "$BASE_VERSION" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
  BASE_MAJOR="${match[1]}"
  BASE_MINOR="${match[2]}"
  BASE_PATCH="${match[3]}"
  NEXT_PATCH="${BASE_MAJOR}.${BASE_MINOR}.$((BASE_PATCH + 1))"
  NEXT_MINOR="${BASE_MAJOR}.$((BASE_MINOR + 1)).0"
  NEXT_MAJOR="$((BASE_MAJOR + 1)).0.0"
fi

if [[ -n "$BUMP_KIND" ]]; then
  if [[ -z "$NEXT_PATCH" ]]; then
    print -r -- "❌ Error: Cannot compute '$BUMP_KIND' bump from '${BASE_VERSION:-None}'." >&2
    exit 1
  fi
  case "$BUMP_KIND" in
    patch) VERSION="$NEXT_PATCH" ;;
    minor) VERSION="$NEXT_MINOR" ;;
    major) VERSION="$NEXT_MAJOR" ;;
  esac
elif [[ -z "$VERSION" ]]; then
  print -r -- "Current version: ${CURRENT_VERSION:-None}"
  print -r -- "Current highest git tag: ${LATEST_GIT_TAG:-None}"
  read -r "VERSION?Enter new version to release (e.g. ${NEXT_PATCH:-1.0.0}): "
fi

VERSION="${VERSION#version/}"
VERSION="${VERSION#v}"

if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  print -r -- "❌ Error: Version '$VERSION' must follow semantic versioning (X.Y.Z)." >&2
  exit 1
fi

TAG_NAME="version/$VERSION"
if [[ "$(git tag --list "$TAG_NAME")" == "$TAG_NAME" ]]; then
  print -r -- "❌ Error: Git tag '$TAG_NAME' already exists." >&2
  exit 1
fi

UNCOMMITTED="$(git status --porcelain --untracked-files=all | awk -v t="$TOML_FILE" -v p="$PROPERTIES_FILE" -v m="$MISE_FILE" -v r="$README_FILE" -v d="$DOCS_INDEX_FILE" -v c="$CHANGELOG_FILE" 'substr($0, 4) != t && substr($0, 4) != p && substr($0, 4) != m && substr($0, 4) != r && substr($0, 4) != d && substr($0, 4) != c && substr($0, 4) !~ /^samples\/.+\/settings\.gradle\.kts$/')"
if [[ -n "$UNCOMMITTED" ]]; then
  print -r -- "⚠️ Working tree has uncommitted changes outside release version files:" >&2
  git status -s >&2
  exit 1
fi

if (( ${#SAMPLE_SETTINGS_FILES[@]} == 0 )); then
  print -r -- "❌ Error: No sample settings files found to update." >&2
  exit 1
fi

if ! grep -Fq 'version = libs.versions.project.get()' "$PLUGIN_BUILD_FILE" || ! grep -Fq 'from(files("../gradle/libs.versions.toml"))' "$BUILD_LOGIC_SETTINGS_FILE"; then
  print -r -- "❌ Error: Plugin and build-logic versions must use the shared Gradle version catalog." >&2
  exit 1
fi

for sample_settings in "${SAMPLE_SETTINGS_FILES[@]}"; do
  if ! grep -Eq 'requested\.id\.id\.startsWith\("dev\.fnc314\.gradle\.plugins\.build-viewer\."\)' "$sample_settings" || ! grep -Eq 'useVersion\("[0-9]+\.[0-9]+\.[0-9]+"\)' "$sample_settings"; then
    print -r -- "❌ Error: '$sample_settings' must pin Build Viewer plugins with pluginManagement resolutionStrategy." >&2
    exit 1
  fi
done

README_PLUGIN_PIN_COUNT="$(grep -Ec 'id\("dev\.fnc314\.gradle\.plugins\.build-viewer\.[^"]+"\) version "[0-9]+\.[0-9]+\.[0-9]+"' "$README_FILE" || true)"
README_COORDINATE_COUNT="$(grep -Ec 'dev\.fnc314\.gradle\.plugins:gradle-build-viewer:[0-9]+\.[0-9]+\.[0-9]+' "$README_FILE" || true)"
if [[ "$README_PLUGIN_PIN_COUNT" -ne 3 || "$README_COORDINATE_COUNT" -ne 1 ]]; then
  print -r -- "❌ Error: README must contain three plugin examples and one artifact coordinate." >&2
  exit 1
fi

DOCS_PLUGIN_PIN_COUNT="$(grep -Ec 'id\("dev\.fnc314\.gradle\.plugins\.build-viewer\.[^"]+"\) version "[0-9]+\.[0-9]+\.[0-9]+"' "$DOCS_INDEX_FILE" || true)"
DOCS_COORDINATE_COUNT="$(grep -Ec 'dev\.fnc314\.gradle\.plugins:gradle-build-viewer:[0-9]+\.[0-9]+\.[0-9]+' "$DOCS_INDEX_FILE" || true)"
DOCS_CLI_JAR_COUNT="$(grep -Ec 'gradle-build-viewer-[0-9]+\.[0-9]+\.[0-9]+-cli\.jar' "$DOCS_INDEX_FILE" || true)"
if [[ "$DOCS_PLUGIN_PIN_COUNT" -ne 3 || "$DOCS_COORDINATE_COUNT" -ne 1 || "$DOCS_CLI_JAR_COUNT" -ne 1 ]]; then
  print -r -- "❌ Error: docs/index.html must contain three plugin examples, one artifact coordinate, and one CLI jar example." >&2
  exit 1
fi

perl -pi -e "s/^[[:space:]]*project[[:space:]]*=[[:space:]]*\"[^\"]+\"/  project = \"$VERSION\"/" "$TOML_FILE"
perl -pi -e "s/^[[:space:]]*version[[:space:]]*=[[:space:]]*.*/version=$VERSION/" "$PROPERTIES_FILE"
perl -pi -e "s/^[[:space:]]*GBV_PROJECT_VERSION[[:space:]]*=[[:space:]]*\"[^\"]+\"/  GBV_PROJECT_VERSION = \"$VERSION\"/" "$MISE_FILE"
for doc_file in "$README_FILE" "$DOCS_INDEX_FILE"; do
  GBV_RELEASE_VERSION="$VERSION" perl -pi -e 's/(id\("dev\.fnc314\.gradle\.plugins\.build-viewer\.[^"]+"\) version ")[0-9]+\.[0-9]+\.[0-9]+/${1}$ENV{GBV_RELEASE_VERSION}/g; s/(dev\.fnc314\.gradle\.plugins:gradle-build-viewer:)[0-9]+\.[0-9]+\.[0-9]+/${1}$ENV{GBV_RELEASE_VERSION}/g; s/(gradle-build-viewer-)[0-9]+\.[0-9]+\.[0-9]+(-cli\.jar)/${1}$ENV{GBV_RELEASE_VERSION}${2}/g' "$doc_file"
done

for sample_settings in "${SAMPLE_SETTINGS_FILES[@]}"; do
  GBV_RELEASE_VERSION="$VERSION" perl -pi -e 's/(useVersion\(")[^"]+("\))/${1}$ENV{GBV_RELEASE_VERSION}${2}/g' "$sample_settings"
  SAMPLE_VERSION="$(sed -n -E 's/.*useVersion\("([0-9]+\.[0-9]+\.[0-9]+)"\).*/\1/p' "$sample_settings" | sort -u)"
  if [[ "$SAMPLE_VERSION" != "$VERSION" ]]; then
    print -r -- "❌ Error: Sample plugin version in '$sample_settings' did not update to '$VERSION'." >&2
    exit 1
  fi
done

for doc_file in "$README_FILE" "$DOCS_INDEX_FILE"; do
  DOC_PLUGIN_VERSIONS="$(sed -n -E 's/.*version "([0-9]+\.[0-9]+\.[0-9]+)".*/\1/p' "$doc_file" | sort -u)"
  DOC_COORDINATE_VERSION="$(sed -n -E 's/.*gradle-build-viewer:([0-9]+\.[0-9]+\.[0-9]+).*/\1/p' "$doc_file" | head -n 1)"
  DOC_CLI_VERSION="$(sed -n -E 's/.*gradle-build-viewer-([0-9]+\.[0-9]+\.[0-9]+)-cli\.jar.*/\1/p' "$doc_file" | sort -u)"
  if [[ "$DOC_PLUGIN_VERSIONS" != "$VERSION" || "$DOC_COORDINATE_VERSION" != "$VERSION" || "$DOC_CLI_VERSION" != "$VERSION" ]]; then
    print -r -- "❌ Error: '$doc_file' plugin examples, coordinates, or CLI jar references do not match '$VERSION'." >&2
    exit 1
  fi
done

if [[ "$(sed -n -E 's/^[[:space:]]*project[[:space:]]*=[[:space:]]*"([^"]+)"/\1/p' "$TOML_FILE" | head -n 1)" != "$VERSION" || "$(sed -n -E 's/^version=(.*)/\1/p' "$PROPERTIES_FILE" | head -n 1)" != "$VERSION" || "$(sed -n -E 's/^[[:space:]]*GBV_PROJECT_VERSION[[:space:]]*=[[:space:]]*"([^"]+)"/\1/p' "$MISE_FILE" | head -n 1)" != "$VERSION" ]]; then
  print -r -- "❌ Error: Shared project version metadata does not match '$VERSION'." >&2
  exit 1
fi

RELEASE_DATE="$(date +%Y-%m-%d)"
LOG_RANGE="HEAD"
if [[ -n "$PREV_GIT_TAG" ]]; then
  LOG_RANGE="${PREV_GIT_TAG}..HEAD"
fi
COMMITS=("${(@f)$(git log "$LOG_RANGE" --no-merges --pretty=format:"%s")}")
COMMITS=("${(@)COMMITS:#}")

ENTRY_LINES=("## version/${VERSION} (${RELEASE_DATE})" "")
if (( ${#COMMITS[@]} == 0 )); then
  ENTRY_LINES+=("- Release version ${VERSION}")
else
  TOTAL_COMMITS=${#COMMITS[@]}
  SHOWN_COUNT=$TOTAL_COMMITS
  if (( SHOWN_COUNT > MAX_CHANGELOG_COMMITS )); then
    SHOWN_COUNT=$MAX_CHANGELOG_COMMITS
  fi
  for (( idx = 1; idx <= SHOWN_COUNT; idx++ )); do
    ENTRY_LINES+=("- ${COMMITS[idx]}")
  done
  if (( TOTAL_COMMITS > MAX_CHANGELOG_COMMITS )); then
    OMITTED=$((TOTAL_COMMITS - MAX_CHANGELOG_COMMITS))
    ENTRY_LINES+=("- *...and ${OMITTED} additional commits omitted*")
  fi
fi

ENTRY_BLOCK="${(F)ENTRY_LINES}"
if [[ -f "$CHANGELOG_FILE" ]]; then
  GBV_ENTRY="$ENTRY_BLOCK" perl -0777 -i -e '
    my $content = do { local $/; <> };
    my $entry = $ENV{GBV_ENTRY} . "\n\n";
    if ($content =~ /^(.*?\n## version\/)/s) {
      $content =~ s/(?=## version\/)/$entry/;
    } else {
      $content .= "\n" . $entry;
    }
    print $content;
  ' "$CHANGELOG_FILE"
else
  print -r -- "# Changelog\n\nAll notable changes across tagged \`version/X.Y.Z\` releases are listed below from newest to oldest. Each release lists up to 20 commit messages, with omitted historical commits summarized on the 21st bullet.\n\n${ENTRY_BLOCK}\n" > "$CHANGELOG_FILE"
fi

git add "$TOML_FILE" "$PROPERTIES_FILE" "$MISE_FILE" "$README_FILE" "$DOCS_INDEX_FILE" "$CHANGELOG_FILE" "${SAMPLE_SETTINGS_FILES[@]}"
git commit -m "chore(release): bump version to $VERSION"

BRANCH="$(git branch --show-current)"
if [[ -z "$BRANCH" ]]; then
  print -ru2 -- "❌ Error: Cannot create a release tag from a detached HEAD."
  exit 1
fi

git tag -a "$TAG_NAME" -m "Release version $VERSION"
print -r -- "✓ Created annotated tag: $TAG_NAME"

if [[ "$NO_PUSH" == true ]]; then
  print -r -- "Tag created locally (--no-push). Push when ready:"
  print -r -- "  git push origin $BRANCH && git push origin $TAG_NAME"
else
  git push origin "$BRANCH"
  git push origin "$TAG_NAME"
  print -r -- "✓ Pushed $BRANCH and $TAG_NAME to origin."
fi
