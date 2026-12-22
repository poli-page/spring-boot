#!/usr/bin/env bash
# scripts/check-release-versions.sh: a release must use the registry's page.poli:sdk,
# never one built from a commit or a local checkout.
#
# Usage: bash scripts/check-release-versions.sh
#
# Fails when:
#   - a tracked Gradle build file (*.gradle.kts, *.gradle) or version catalog (*.toml)
#     resolves from something other than the registry: a composite build
#     (includeBuild), the local Maven repository (mavenLocal), a flat directory
#     (flatDir) or a Gradle source dependency (sourceControl, gitRepository);
#   - the build declares no page.poli:sdk:X.Y.Z, or the registry does not have that
#     version.
#
# The release's major.minor against the SDK and the API contract is checked by
# .github/scripts/check-release-versions.sh.
#
# MAVEN_REPOSITORY overrides the registry (default: Maven Central), ROOT the
# repository to check (default: this script's repository). Both exist for the tests.

set -euo pipefail

ROOT="${ROOT:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
MAVEN_REPOSITORY="${MAVEN_REPOSITORY:-https://repo1.maven.org/maven2}"

fail() { echo "check-release-versions: $1" >&2; exit 1; }

build_files=()
while IFS= read -r f; do build_files+=("$f"); done < <(git -C "$ROOT" ls-files -- '*.gradle.kts' '*.gradle' '*.toml')
[ "${#build_files[@]}" -gt 0 ] || fail "no tracked Gradle build file found"

# Lines of the build files, comments aside.
code="$(cd "$ROOT" && grep -HnE '' -- "${build_files[@]}" | grep -vE '^[^:]+:[0-9]+:[[:space:]]*(//|#|\*|/\*)' || true)"

vcs="$(grep -E '(^|[^[:alnum:]_])(includeBuild|mavenLocal|flatDir|sourceControl|gitRepository)([^[:alnum:]_]|$)' <<<"$code" || true)"
if [ -n "$vcs" ]; then
    echo "$vcs" >&2
    fail "a release must resolve page.poli:sdk from the registry, but the build above uses a composite build, a local repository or a source dependency"
fi

versions="$(grep -oE "page\\.poli:sdk:[^\"'[:space:])]+" <<<"$code" | sed 's/^page\.poli:sdk://' | sort -u || true)"
[ -n "$versions" ] || fail "no Gradle build file declares page.poli:sdk:X.Y.Z"

while IFS= read -r sdk; do
    [[ "$sdk" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[A-Za-z0-9.-]+)?$ ]] || fail "page.poli:sdk '$sdk' is not a plain version"
    pom="$MAVEN_REPOSITORY/page/poli/sdk/$sdk/sdk-$sdk.pom"
    curl -fsSL -o /dev/null "$pom" 2>/dev/null || fail "the registry has no page.poli:sdk $sdk ($pom)"
    echo "page.poli:sdk $sdk is in the registry"
done <<<"$versions"
