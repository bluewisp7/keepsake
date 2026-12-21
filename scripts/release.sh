#!/usr/bin/env bash
# Releases Keepsake: builds and signs the APK, tags, pushes to both hosts, and publishes a release with
# the APK and its checksum on GitHub and on GitLab.
#
#   scripts/release.sh X.Y.Z                 build, sign, verify, tag, push, publish
#   scripts/release.sh X.Y.Z --dry-run      everything local (build, sign, verify, notes), nothing published
#   scripts/release.sh X.Y.Z --publish-only keepsake-X.Y.Z.apk
#                                           skip build and tagging: publish an existing APK for an existing
#                                           tag, on whichever host has no release for it yet (retries, backfill)
#
# The release key never leaves this machine: signing happens here, with the keystore named in local.properties.
# Tokens are read from files in $KEEPSAKE_TOKEN_DIR (default ~/.config/keepsake-release) and handed to curl
# through a config on stdin, so they are never printed or put on a command line:
#   github_token  fine-grained token for the GitHub repo, Contents: read and write
#   gitlab_token  project access token for the GitLab project, scope api
#
# The notes are the fastlane changelog, then the commits since the last tag grouped with emojis
# (scripts/release-notes.sh). After the tag is pushed, .github/workflows/release-verify.yml rebuilds the APK
# on GitHub and adds a line to the GitHub release when it matches the published one.
#
# Before running: bump the version (its own commit, see CLAUDE.md), add the fastlane changelog for the new
# versionCode and the version's section in CHANGELOG.md, and merge to main. The script refuses to go on if any of that is missing.
set -euo pipefail

GITHUB_REPO="bluewisp7/keepsake"
GITLAB_PROJECT="bluewisp7/keepsake"
TOKEN_DIR="${KEEPSAKE_TOKEN_DIR:-$HOME/.config/keepsake-release}"

die() { echo "error: $*" >&2; exit 1; }
info() { echo "==> $*"; }

# ---- arguments
VERSION="${1:-}"
[ -n "$VERSION" ] || die "usage: scripts/release.sh X.Y.Z [--dry-run | --publish-only <apk>]"
shift
DRY_RUN=0
PUBLISH_ONLY=""
while [ $# -gt 0 ]; do
  case "$1" in
    --dry-run) DRY_RUN=1 ;;
    --publish-only) shift; PUBLISH_ONLY="${1:-}"; [ -f "$PUBLISH_ONLY" ] || die "--publish-only needs an existing APK file" ;;
    *) die "unknown option $1" ;;
  esac
  shift
done
echo "$VERSION" | grep -qE '^[0-9]+\.[0-9]+\.[0-9]+$' || die "version must look like 1.2.3"

cd "$(git rev-parse --show-toplevel)"
TAG="v$VERSION"
IFS=. read -r MAJOR MINOR PATCH <<< "$VERSION"
CODE=$((MAJOR * 10000 + MINOR * 100 + PATCH))
OUT="build/release"

# ---- checks that need no network
GRADLE_VERSION="$(grep -E '^[[:space:]]*versionName[[:space:]]*=' app/build.gradle | sed -n 1p | sed -E 's/.*"([^"]+)".*/\1/')"
[ "$GRADLE_VERSION" = "$VERSION" ] || die "app/build.gradle says versionName $GRADLE_VERSION, not $VERSION (bump it first, as its own commit)"
CHANGELOG="fastlane/metadata/android/en-US/changelogs/$CODE.txt"
[ -f "$CHANGELOG" ] || die "missing $CHANGELOG (the release notes start from it)"
grep -qE "^## $VERSION( |$)" CHANGELOG.md || die "CHANGELOG.md has no '## $VERSION' section (add it with the release notes, before the bump)"
EXPECTED_FP="$(grep -oE '([0-9A-F]{2}:){31}[0-9A-F]{2}' README.md | sed -n 1p | tr -d ':' | tr 'A-F' 'a-f')"
[ -n "$EXPECTED_FP" ] || die "no signing certificate fingerprint found in README.md"

if [ -z "$PUBLISH_ONLY" ]; then
  [ -z "$(git status --porcelain)" ] || die "the working tree is not clean"
  [ "$(git rev-parse --abbrev-ref HEAD)" = "main" ] || die "release from main"
  if git rev-parse -q --verify "refs/tags/$TAG" > /dev/null; then
    [ $DRY_RUN -eq 1 ] && echo "warning: tag $TAG already exists (fine for a dry run)" || die "tag $TAG already exists"
  fi
else
  git rev-parse -q --verify "refs/tags/$TAG" > /dev/null || die "--publish-only needs the tag $TAG to exist and be pushed"
fi
if [ $DRY_RUN -eq 0 ]; then
  [ -s "$TOKEN_DIR/github_token" ] || die "missing $TOKEN_DIR/github_token"
  [ -s "$TOKEN_DIR/gitlab_token" ] || die "missing $TOKEN_DIR/gitlab_token"
fi

# ---- build and sign
mkdir -p "$OUT"
if [ -z "$PUBLISH_ONLY" ]; then
  info "tests and release build"
  ./gradlew clean test assembleRelease --console=plain -q
  SRC="app/build/outputs/apk/release/app-release.apk"
  [ -f "$SRC" ] || die "no signed APK (is KEYSTORE_PATH set in local.properties?)"
else
  SRC="$PUBLISH_ONLY"
fi
APK="$OUT/keepsake-$VERSION.apk"
[ "$SRC" -ef "$APK" ] || cp "$SRC" "$APK"

# ---- verify what is about to be published
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$(sed -n 's/^sdk\.dir=//p' local.properties 2> /dev/null)}}"
BT="$SDK/build-tools/$(ls -1 "$SDK/build-tools" | sort -V | tail -1)"
[ -x "$BT/apksigner" ] || die "apksigner not found under $SDK/build-tools"
info "checking the signature"
CERT="$("$BT/apksigner" verify --print-certs "$APK" | sed -n 's/.*certificate SHA-256 digest: //p' | sed -n 1p)"
[ "$CERT" = "$EXPECTED_FP" ] || die "signed with $CERT, expected $EXPECTED_FP (the fingerprint in README.md)"
BADGING="$("$BT/aapt2" dump badging "$APK" | sed -n 1p)"
echo "$BADGING" | grep -q "versionName='$VERSION'" || die "the APK is not version $VERSION: $BADGING"
echo "$BADGING" | grep -q "versionCode='$CODE'" || die "the APK does not have versionCode $CODE: $BADGING"
SHA="$(shasum -a 256 "$APK" | cut -d' ' -f1)"
FP_COLONS="$(echo "$EXPECTED_FP" | tr 'a-f' 'A-F' | sed -E 's/(..)/\1:/g; s/:$//')"

NOTES="$OUT/notes-$VERSION.md"
NOTES_REF=HEAD
[ -z "$PUBLISH_ONLY" ] || NOTES_REF="$TAG"
{
  cat "$CHANGELOG"
  printf '\n'
  scripts/release-notes.sh "$NOTES_REF" "$TAG"
  printf '\nAndroid 14 or newer. Needs the all-files permission to read your folder.\n'
  printf '\nQuestions, bugs or ideas: open an issue at https://github.com/%s/issues or email bluewisp7@proton.me.\n' "$GITHUB_REPO"
  printf '\n**keepsake-%s.apk** SHA-256:\n```\n%s\n```\n' "$VERSION" "$SHA"
  printf '\nSigning certificate SHA-256 (the same for every release):\n```\n%s\n```\n' "$FP_COLONS"
} > "$NOTES"

echo
echo "  version   $VERSION (code $CODE), tag $TAG"
echo "  apk       $APK ($(wc -c < "$APK" | tr -d ' ') bytes)"
echo "  sha256    $SHA"
echo "  signed by the expected key"
echo "  notes     $NOTES"
if [ $DRY_RUN -eq 1 ]; then
  echo; info "dry run: nothing tagged, pushed or published"; exit 0
fi

# ---- tag and push (both hosts: origin has two push URLs)
if [ -z "$PUBLISH_ONLY" ]; then
  info "tagging and pushing"
  TZ=UTC git -c tag.gpgSign=false tag -a "$TAG" -m "Keepsake $VERSION"
  git push origin main "$TAG"
fi

json_field() { python3 -c "import sys,json; d=json.loads(sys.stdin.read(), strict=False); v=d.get('$1', ''); print(v if v is not None else '')"; }

# ---- GitHub
gh_api() {
  printf 'header = "Authorization: Bearer %s"\n' "$(cat "$TOKEN_DIR/github_token")" |
    curl -sS -K - -H "Accept: application/vnd.github+json" -H "X-GitHub-Api-Version: 2022-11-28" "$@"
}
publish_github() {
  info "GitHub release"
  local rel id
  rel="$(gh_api "https://api.github.com/repos/$GITHUB_REPO/releases/tags/$TAG")"
  id="$(echo "$rel" | json_field id)"
  if [ -n "$id" ]; then
    echo "    already exists, skipping ($(echo "$rel" | json_field html_url))"
    return
  fi
  python3 - "$TAG" "$VERSION" "$NOTES" > "$OUT/github-release.json" <<'EOF'
import json, sys
tag, version, notes = sys.argv[1:4]
print(json.dumps({"tag_name": tag, "name": "Keepsake " + version, "body": open(notes).read(),
                  "draft": False, "prerelease": False}))
EOF
  rel="$(gh_api -X POST "https://api.github.com/repos/$GITHUB_REPO/releases" -d "@$OUT/github-release.json")"
  id="$(echo "$rel" | json_field id)"
  [ -n "$id" ] || die "GitHub did not create the release: $rel"
  gh_api -X POST -H "Content-Type: application/vnd.android.package-archive" --data-binary "@$APK" \
    "https://uploads.github.com/repos/$GITHUB_REPO/releases/$id/assets?name=keepsake-$VERSION.apk" > /dev/null
  local got
  got="$(curl -sSL "https://github.com/$GITHUB_REPO/releases/download/$TAG/keepsake-$VERSION.apk" | shasum -a 256 | cut -d' ' -f1)"
  [ "$got" = "$SHA" ] || die "the APK downloaded from GitHub does not match (got $got)"
  echo "    ok: $(echo "$rel" | json_field html_url), download verified"
}

# ---- GitLab (the APK goes to the generic package registry, the release links to it)
gl_api() { printf 'header = "PRIVATE-TOKEN: %s"\n' "$(cat "$TOKEN_DIR/gitlab_token")" | curl -sS -K - "$@"; }
publish_gitlab() {
  info "GitLab release"
  local p="${GITLAB_PROJECT//\//%2F}" rel pid url got
  rel="$(gl_api "https://gitlab.com/api/v4/projects/$p/releases/$TAG")"
  if [ -n "$(echo "$rel" | json_field tag_name)" ]; then
    echo "    already exists, skipping"
    return
  fi
  pid="$(gl_api "https://gitlab.com/api/v4/projects/$p" | json_field id)"
  [ -n "$pid" ] || die "cannot read the GitLab project"
  url="https://gitlab.com/api/v4/projects/$pid/packages/generic/keepsake/$VERSION/keepsake-$VERSION.apk"
  gl_api -X PUT -H "Content-Type: application/octet-stream" --upload-file "$APK" "$url" > /dev/null
  got="$(curl -sSL "$url" | shasum -a 256 | cut -d' ' -f1)"
  [ "$got" = "$SHA" ] || die "the APK downloaded from GitLab does not match (got $got)"
  python3 - "$TAG" "$VERSION" "$NOTES" "$url" > "$OUT/gitlab-release.json" <<'EOF'
import json, sys
tag, version, notes, url = sys.argv[1:5]
print(json.dumps({"tag_name": tag, "name": "Keepsake " + version, "description": open(notes).read(),
                  "assets": {"links": [{"name": "keepsake-%s.apk" % version, "url": url, "link_type": "package"}]}}))
EOF
  rel="$(gl_api -X POST -H "Content-Type: application/json" "https://gitlab.com/api/v4/projects/$p/releases" -d "@$OUT/gitlab-release.json")"
  [ -n "$(echo "$rel" | json_field tag_name)" ] || die "GitLab did not create the release: $rel"
  echo "    ok: https://gitlab.com/$GITLAB_PROJECT/-/releases/$TAG, download verified"
}

publish_github
publish_gitlab
echo; info "released $TAG"
