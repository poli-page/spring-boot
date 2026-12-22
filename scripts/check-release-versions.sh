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
#   - a repository is declared with a literal address that is not Maven Central or
#     the Gradle plugin portal (maven("https://jitpack.io"), a file: or relative
#     url, ivy), because such a repository can serve a build of a commit;
#   - the build declares no page.poli:sdk, a declaration is not in one of the three
#     forms below (so none passes unread), or the registry does not have a version.
#
# The forms read are those of .github/scripts/check-release-versions.sh:
#   "page.poli:sdk:X.Y.Z"                                  (string notation)
#   group = "page.poli", name = "sdk", version = "X.Y.Z"   (named arguments; `:` in Groovy)
#   module = "page.poli:sdk", version = "X.Y.Z"            (version catalog)
#
# The release's major.minor against the SDK and the API contract is checked by
# .github/scripts/check-release-versions.sh.
#
# CHECK_RELEASE_MAVEN_REPOSITORY overrides the registry (default: Maven Central),
# CHECK_RELEASE_ROOT the repository to check (default: this script's repository).
# Both exist for the tests.

set -euo pipefail

ROOT="${CHECK_RELEASE_ROOT:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
MAVEN_REPOSITORY="${CHECK_RELEASE_MAVEN_REPOSITORY:-https://repo1.maven.org/maven2}"

fail() { echo "scripts/check-release-versions: $1" >&2; exit 1; }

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

# A repository declared with an address literal other than Maven Central or the Gradle
# plugin portal (an address held in a variable is the publishing target's, not read).
repo_decl='(^|[^[:alnum:]_.])(maven[[:space:]]*\(|setUrl|url[[:space:]]*(=|\())'
other_repo="$(
    {
        grep -E "$repo_decl" <<<"$code" | grep -E "[\"']" | grep -vE 'https://(repo1\.maven\.org|repo\.maven\.apache\.org|plugins\.gradle\.org)/' || true
        grep -E '(^|[^[:alnum:]_.])ivy([^[:alnum:]_]|$)' <<<"$code" || true
    } | sort -u
)"
if [ -n "$other_repo" ]; then
    echo "$other_repo" >&2
    fail "a release must resolve page.poli:sdk from Maven Central, but the build above declares another repository"
fi

q="[\"']"
v="([^\"']*)"
s='[[:space:]]*'
string_form="${q}page\\.poli:sdk:${v}${q}"
named_form="group${s}[:=]${s}${q}page\\.poli${q}${s},${s}name${s}[:=]${s}${q}sdk${q}${s},${s}version${s}[:=]${s}${q}${v}${q}"
catalog_form="module${s}=${s}${q}page\\.poli:sdk${q}${s},${s}version${s}=${s}${q}${v}${q}"

declarations="$(grep -E 'page\.poli([^.[:alnum:]_-]|$)' <<<"$code" | grep -E '(^|[^.[:alnum:]_-])sdk([^.[:alnum:]_-]|$)' || true)"
[ -n "$declarations" ] || fail "no Gradle build file declares page.poli:sdk"

versions=""
while IFS= read -r line; do
    where="$(cut -d: -f1,2 <<<"$line")"
    content="${line#*:*:}"
    if [[ "$content" =~ $string_form ]] || [[ "$content" =~ $named_form ]] || [[ "$content" =~ $catalog_form ]]; then
        versions+="${BASH_REMATCH[1]}"$'\n'
    else
        fail "cannot read the page.poli:sdk version in $where: '$content'. Declare it as \"page.poli:sdk:X.Y.Z\""
    fi
done <<<"$declarations"
versions="$(sort -u <<<"$versions" | sed '/^$/d')"

while IFS= read -r sdk; do
    [[ "$sdk" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[A-Za-z0-9.-]+)?$ ]] || fail "page.poli:sdk '$sdk' is not a plain version"
    pom="$MAVEN_REPOSITORY/page/poli/sdk/$sdk/sdk-$sdk.pom"
    curl -fsSL --retry 2 --connect-timeout 10 --max-time 60 -o /dev/null "$pom" || fail "cannot fetch page.poli:sdk $sdk from the registry ($pom): see the curl error above"
    echo "page.poli:sdk $sdk is in the registry"
done <<<"$versions"
