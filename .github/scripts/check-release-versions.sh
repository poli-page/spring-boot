#!/usr/bin/env bash
# .github/scripts/check-release-versions.sh: a release's major.minor must be the
# pinned API contract's and the required page.poli:sdk's.
#
# Usage: .github/scripts/check-release-versions.sh X.Y.Z   (or vX.Y.Z, or a prerelease)
#
# The starters share their major.minor with the Poli Page API, and starter 0.N
# requires page.poli:sdk 0.N.x. This script:
#   - fails unless README.md and the docs name the release's major.minor, and
#     no longer the previous one outside their compatibility tables;
#   - fails unless every page.poli:sdk dependency in the tracked Gradle build
#     files and version catalogs is a plain version X.Y.Z (no range, no dynamic
#     or SNAPSHOT version) with the release's major.minor, and on any
#     declaration of it the script cannot read: the published POM and Gradle
#     module file carry that version;
#   - reads the contract commit pinned in api-contract.pin (never its `vX.Y.Z`
#     label), lists the contract repository's tags, and fails unless that
#     commit carries a stable tag vX.Y.Z with the release's major.minor.
# Patch numbers are free.
#
# Run by the Release workflow. API_CONTRACT_REMOTE overrides the contract
# repository (to check against a local one).

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REMOTE="${API_CONTRACT_REMOTE:-https://github.com/poli-page/api-contract.git}"

fail() { echo "check-release-versions: $1" >&2; exit 1; }

[ "$#" -eq 1 ] || fail "usage: $(basename "$0") X.Y.Z"
version="${1#v}"
if ! [[ "$version" =~ ^([0-9]+)\.([0-9]+)\.[0-9]+(-[A-Za-z0-9.-]+)?$ ]]; then
    fail "release version '$1' is not X.Y.Z"
fi
release_minor="${BASH_REMATCH[1]}.${BASH_REMATCH[2]}"

# page.poli:sdk: X.Y.Z of the release's major.minor, wherever the build declares
# it. Every tracked Gradle build file (*.gradle.kts, *.gradle) and version
# catalog (*.toml) line that names the page.poli group and the sdk artifact,
# comments aside, must be one of the forms below; any other form fails, so a
# declaration this script cannot read never passes unchecked:
#   "page.poli:sdk:X.Y.Z"                                  (string notation)
#   group = "page.poli", name = "sdk", version = "X.Y.Z"   (named arguments; `:` in Groovy)
#   module = "page.poli:sdk", version = "X.Y.Z"            (version catalog)
# Single or double quotes alike.
q="[\"']"
v="([^\"']*)"
s='[[:space:]]*'
string_form="${q}page\\.poli:sdk:${v}${q}"
named_form="group${s}[:=]${s}${q}page\\.poli${q}${s},${s}name${s}[:=]${s}${q}sdk${q}${s},${s}version${s}[:=]${s}${q}${v}${q}"
catalog_form="module${s}=${s}${q}page\\.poli:sdk${q}${s},${s}version${s}=${s}${q}${v}${q}"

build_files=()
while IFS= read -r f; do build_files+=("$f"); done < <(git -C "$REPO_ROOT" ls-files -- '*.gradle.kts' '*.gradle' '*.toml')
[ "${#build_files[@]}" -gt 0 ] || fail "no tracked Gradle build file found"
declarations="$(
    cd "$REPO_ROOT" &&
        grep -HnE 'page\.poli([^.[:alnum:]_-]|$)' -- "${build_files[@]}" |
        grep -E '(^|[^.[:alnum:]_-])sdk([^.[:alnum:]_-]|$)' |
        grep -vE '^[^:]+:[0-9]+:[[:space:]]*(//|#|\*|/\*)' || true
)"
[ -n "$declarations" ] || fail "no Gradle build file declares page.poli:sdk"
while IFS= read -r line; do
    where="${line%%:*}"
    content="${line#*:*:}"
    content="${content#"${content%%[![:space:]]*}"}"
    if [[ "$content" =~ $string_form ]] || [[ "$content" =~ $named_form ]] || [[ "$content" =~ $catalog_form ]]; then
        sdk="${BASH_REMATCH[1]}"
    else
        fail "cannot read the page.poli:sdk version in $where: '$content'. Declare it as \"page.poli:sdk:X.Y.Z\" (a version catalog's version.ref and a version set elsewhere are not read)"
    fi
    if ! [[ "$sdk" =~ ^([0-9]+)\.([0-9]+)\.[0-9]+$ ]]; then
        fail "release v$version needs page.poli:sdk $release_minor.x as a plain X.Y.Z version, but $where requires '$sdk'"
    fi
    sdk_minor="${BASH_REMATCH[1]}.${BASH_REMATCH[2]}"
    if [ "$sdk_minor" != "$release_minor" ]; then
        fail "release v$version and the required page.poli:sdk $sdk ($where) differ in major.minor: require page.poli:sdk $release_minor.x, or release v$sdk_minor.x"
    fi
    echo "page.poli:sdk $sdk is required ($where), matching release v$version"
done <<<"$declarations"

# README.md and the docs name the release's minor, and no longer the one before
# it (rows of a compatibility table and the migration guide aside).
previous_minor="$(sed -n 's/^## \[\([0-9]*\.[0-9]*\)\..*/\1/p' "$REPO_ROOT/CHANGELOG.md" | grep -vxF "$release_minor" | sed 1q || true)"
lines_naming() { # lines_naming <X.Y> <file>...
    (cd "$REPO_ROOT" && grep -HnE "(^|[^0-9.])${1/./\\.}([^0-9]|$)" -- "${@:2}" | grep -vE '^[^:]+:[0-9]+:[[:space:]]*\|' || true)
}
docs=docs/src/content/docs
for page in README.md "$docs"/{getting-started/install,reference/sdk,support/changelog}.mdx; do
    [ -f "$REPO_ROOT/$page" ] || fail "$page not found"
    [ -n "$(lines_naming "$release_minor" "$page")" ] || fail "$page does not name $release_minor: update the versions it states"
done
if [ -n "$previous_minor" ]; then
    pages=()
    while IFS= read -r page; do pages+=("$page"); done < <(git -C "$REPO_ROOT" ls-files -- README.md "$docs" | grep -vF "$docs/support/migration.mdx")
    stale="$(lines_naming "$previous_minor" "${pages[@]}")"
    if [ -n "$stale" ]; then
        echo "$stale" >&2
        fail "the lines above still name $previous_minor, the minor before release v$version"
    fi
fi
echo "README.md and the docs name $release_minor"

# The first line of api-contract.pin: "<40-hex commit> vX.Y.Z", read by every workflow that runs the contract.
contract_sha="$(sed -n '1s/^\([0-9a-f]\{40\}\) v[0-9][0-9A-Za-z.-]*$/\1/p' "$REPO_ROOT/api-contract.pin" 2>/dev/null || true)"
[ -n "$contract_sha" ] || fail "api-contract.pin: the first line must be '<40-hex commit> vX.Y.Z'"

tags="$(git ls-remote --tags "$REMOTE")" || fail "cannot list the tags of $REMOTE"

# An annotated tag is listed twice: its own object, then `^{}` with the commit
# it points at. A lightweight tag is listed once, with its commit.
stable_tags="$(
    awk -v sha="$contract_sha" '$1 == sha { ref = $2; sub(/^refs\/tags\//, "", ref); sub(/\^\{\}$/, "", ref); print ref }' <<<"$tags" \
        | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | sort -u -V || true
)"
short_sha="${contract_sha:0:8}"
if [ -z "$stable_tags" ]; then
    fail "release v$version needs the API contract v$release_minor.x, but the pinned contract commit $short_sha has no stable vX.Y.Z tag: pin a released contract"
fi

while IFS= read -r tag; do
    if [[ "$tag" =~ ^v([0-9]+)\.([0-9]+)\. ]] && [ "${BASH_REMATCH[1]}.${BASH_REMATCH[2]}" = "$release_minor" ]; then
        echo "API contract $tag ($short_sha) matches release v$version"
        exit 0
    fi
done <<<"$stable_tags"

pinned="$(tr '\n' ' ' <<<"$stable_tags" | sed 's/ $//')"
# The newest of the commit's tags, which may carry two (an unchanged contract).
[[ "$(tail -n 1 <<<"$stable_tags")" =~ ^v([0-9]+)\.([0-9]+)\. ]]
fail "release v$version and the pinned API contract $pinned ($short_sha) differ in major.minor: pin the contract v$release_minor.x, or release v${BASH_REMATCH[1]}.${BASH_REMATCH[2]}.x"
