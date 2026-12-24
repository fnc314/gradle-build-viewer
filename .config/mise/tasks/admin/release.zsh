#!/usr/bin/env zsh
#MISE description="Bump version in gradle/libs.versions.toml, gradle.properties, and mise.toml, create git tag (version/X.Y.Z), and push by default"
#MISE alias="release"
#USAGE arg "[version]" help="Semantic version (e.g. 1.0.0) or bump level (patch, minor, major)"
#USAGE flag "--patch" help="Bump patch version (X.Y.(Z+1))"
#USAGE flag "--minor" help="Bump minor version (X.(Y+1).0)"
#USAGE flag "--major" help="Bump major version ((X+1).0.0)"
#USAGE flag "-n --no-push" help="Skip push, creating commit and tag locally only"

set -euo pipefail

cd "${MISE_PROJECT_ROOT}" || exit

TOML_FILE="gradle/libs.versions.toml"
PROPERTIES_FILE="gradle.properties"
MISE_FILE="mise.toml"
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
    -n|--no-push)
      NO_PUSH=true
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
LATEST_GIT_TAG="$(git tag --no-column -l "version/*" | sort -V | tail -n 1)"
LATEST_GIT_TAG="${LATEST_GIT_TAG#version/}"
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

UNCOMMITTED="$(git status --porcelain | awk -v t="$TOML_FILE" -v p="$PROPERTIES_FILE" -v m="$MISE_FILE" 'substr($0, 4) != t && substr($0, 4) != p && substr($0, 4) != m')"
if [[ -n "$UNCOMMITTED" ]]; then
  print -r -- "⚠️ Working tree has uncommitted changes outside release version files:" >&2
  git status -s >&2
  exit 1
fi

perl -pi -e "s/^[[:space:]]*project[[:space:]]*=[[:space:]]*\"[^\"]+\"/  project = \"$VERSION\"/" "$TOML_FILE"
perl -pi -e "s/^[[:space:]]*version[[:space:]]*=[[:space:]]*.*/version=$VERSION/" "$PROPERTIES_FILE"
perl -pi -e "s/^[[:space:]]*GBV_PROJECT_VERSION[[:space:]]*=[[:space:]]*\"[^\"]+\"/  GBV_PROJECT_VERSION = \"$VERSION\"/" "$MISE_FILE"

git add "$TOML_FILE" "$PROPERTIES_FILE" "$MISE_FILE"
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
