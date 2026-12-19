#!/usr/bin/env bash
# Prints the "What's changed" part of the release notes as Markdown, grouped by conventional-commit type.
#
#   scripts/release-notes.sh            commits since the last v* tag, up to HEAD
#   scripts/release-notes.sh v0.4.0     commits of that tag, since the v* tag before it
#   scripts/release-notes.sh HEAD v0.4.0
#                                       commits up to HEAD, for a tag about to be made (names the compare link)
#
# User-facing groups first (feat, fix, perf), the rest folded into "Under the hood". Merge commits and the
# version-bump commit are left out. scripts/release.sh appends this to the fastlane changelog.
set -euo pipefail

TARGET="${1:-HEAD}"
NEXT_NAME="${2:-}"
TAB=$'\t'
cd "$(git rev-parse --show-toplevel)"
git rev-parse -q --verify "$TARGET^{commit}" > /dev/null || { echo "error: unknown ref $TARGET" >&2; exit 1; }

PREV="$(git describe --tags --abbrev=0 --match 'v[0-9]*' "$TARGET^" 2> /dev/null || true)"
RANGE="${PREV:+$PREV..}$TARGET"

# type<TAB>description, one per commit, oldest first
COMMITS="$(git log --no-merges --reverse --format='%s' "$RANGE" | sed -nE \
  -e '/^chore: up version to /d' \
  -e "s/^([a-z]+)(\\([^)]*\\))?!?: +(.+)\$/\\1${TAB}\\3/p")"

# prints one section: heading, then the commits of the given types as a list
section() {
  local heading="$1"; shift
  local lines=""
  for type in "$@"; do
    lines+="$(printf '%s\n' "$COMMITS" | awk -F'\t' -v t="$type" '$1 == t { print $2 }')"$'\n'
  done
  lines="$(printf '%s' "$lines" | sed '/^$/d')"
  [ -n "$lines" ] || return 0
  printf '\n### %s\n\n' "$heading"
  # capitalise the first letter of each line
  printf '%s\n' "$lines" | awk '{ print "- " toupper(substr($0, 1, 1)) substr($0, 2) }'
}

USER_FACING="$(section '✨ New' feat; section '🐛 Fixes' fix; section '⚡ Faster' perf)"
UNDER_HOOD="$(section '♻️ Refactoring' refactor; section '🧪 Tests' test; section '📝 Docs' docs;
  section '📦 Build and dependencies' build ci; section '🔧 Chores' chore style)"

echo "## What's changed"
if [ -n "$USER_FACING" ]; then
  printf '%s\n' "$USER_FACING"
else
  printf '\nNo user-facing changes in this release.\n'
fi
if [ -n "$UNDER_HOOD" ]; then
  printf '\n<details>\n<summary>🧰 Under the hood</summary>\n%s\n\n</details>\n' "$UNDER_HOOD"
fi
if [ -n "$PREV" ]; then
  NEXT="${NEXT_NAME:-$(git describe --tags --exact-match --match 'v[0-9]*' "$TARGET" 2> /dev/null || echo "$TARGET")}"
  [ "$NEXT" = "HEAD" ] && NEXT="main"
  printf '\n**Full changelog:** https://github.com/bluewisp7/keepsake/compare/%s...%s\n' "$PREV" "$NEXT"
fi
