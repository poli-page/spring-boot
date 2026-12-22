#!/usr/bin/env bash
# Tests of scripts/check-release-versions.sh: bash scripts/check-release-versions.test.sh
# Each case builds a throwaway git repository and a file:// registry, so it needs no network.

set -uo pipefail

SCRIPT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/check-release-versions.sh"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

# A registry that has page.poli:sdk 0.19.0 only.
mkdir -p "$WORK/registry/page/poli/sdk/0.19.0"
: >"$WORK/registry/page/poli/sdk/0.19.0/sdk-0.19.0.pom"

failures=0
n=0

# run_case <name> <expected: pass|fail> <settings content> <build content> [build file, default lib/build.gradle.kts]
run_case() {
    local name="$1" expected="$2" settings="$3" build="$4" file="${5:-lib/build.gradle.kts}" repo status
    n=$((n + 1))
    repo="$WORK/repo$n"
    mkdir -p "$repo/$(dirname "$file")"
    printf '%s\n' "$settings" >"$repo/settings.gradle.kts"
    printf '%s\n' "$build" >"$repo/$file"
    git -C "$repo" init -q
    git -C "$repo" add -A
    CHECK_RELEASE_ROOT="$repo" CHECK_RELEASE_MAVEN_REPOSITORY="file://$WORK/registry" bash "$SCRIPT" >"$WORK/out" 2>&1
    status=$?
    if { [ "$expected" = pass ] && [ "$status" -eq 0 ]; } || { [ "$expected" = fail ] && [ "$status" -ne 0 ]; }; then
        echo "ok   $name"
    else
        echo "FAIL $name (expected $expected, exit $status)"
        cat "$WORK/out"
        failures=$((failures + 1))
    fi
}

good_settings='rootProject.name = "x"'
good_build='dependencies { api("page.poli:sdk:0.19.0") }'

run_case "registry sdk passes" pass "$good_settings" "$good_build"
run_case "composite build fails" fail 'includeBuild("../sdk-java")' "$good_build"
run_case "composite build in a build file fails" fail "$good_settings" "includeBuild(\"../sdk-java\")
$good_build"
run_case "mavenLocal fails" fail "$good_settings" "repositories { mavenLocal() }
$good_build"
run_case "flatDir fails" fail "$good_settings" "repositories { flatDir { dirs(\"libs\") } }
$good_build"
run_case "source dependency fails" fail 'sourceControl { gitRepository(uri("https://example.com/sdk.git")) { producesModule("page.poli:sdk") } }' "$good_build"
run_case "commented includeBuild passes" pass '// includeBuild("../sdk-java")' "$good_build"
run_case "sdk missing from the registry fails" fail "$good_settings" 'dependencies { api("page.poli:sdk:0.20.0") }'
run_case "no sdk declaration fails" fail "$good_settings" 'dependencies { }'
run_case "gitRepository alone fails" fail "$good_settings" "$good_build
gitRepository(uri(\"https://example.com/sdk.git\"))"
run_case "version with a range fails" fail "$good_settings" 'dependencies { api("page.poli:sdk:0.+") }'
run_case "version held in a variable fails" fail "$good_settings" 'dependencies { api("page.poli:sdk:$sdkVersion") }'
run_case "jitpack repository fails" fail "$good_settings" "repositories { maven(\"https://jitpack.io\") }
$good_build"
run_case "maven block with a file url fails" fail "$good_settings" "repositories { maven { url = uri(\"file:///home/me/sdk-java/build/repo\") } }
$good_build"
run_case "maven with a relative url fails" fail "$good_settings" "repositories { maven(url = \"../sdk-java/build/repo\") }
$good_build"
run_case "ivy repository fails" fail "$good_settings" "repositories { ivy { url = uri(\"https://example.com/ivy\") } }
$good_build"
run_case "mavenCentral and the plugin portal pass" pass "$good_settings" "repositories { mavenCentral(); gradlePluginPortal(); maven(\"https://plugins.gradle.org/m2/\") }
$good_build"
run_case "Groovy build file passes" pass "$good_settings" "dependencies { api 'page.poli:sdk:0.19.0' }" lib/build.gradle
run_case "named arguments pass" pass "$good_settings" 'dependencies { api(group = "page.poli", name = "sdk", version = "0.19.0") }'
run_case "named arguments with a version missing from the registry fail" fail "$good_settings" 'dependencies { api(group = "page.poli", name = "sdk", version = "0.20.0") }'
run_case "catalog declaration passes" pass "$good_settings" 'sdk = { module = "page.poli:sdk", version = "0.19.0" }' gradle/libs.versions.toml
run_case "catalog version missing from the registry fails" fail "$good_settings" 'sdk = { module = "page.poli:sdk", version = "0.20.0" }' gradle/libs.versions.toml
run_case "catalog version.ref fails (unread)" fail "$good_settings" 'sdk = { module = "page.poli:sdk", version.ref = "sdk" }' gradle/libs.versions.toml
run_case "a second declaration missing from the registry fails" fail "$good_settings" "$good_build
dependencies { api(\"page.poli:sdk:0.20.0\") }"

[ "$failures" -eq 0 ] || { echo "$failures of $n cases failed"; exit 1; }
echo "all $n cases passed"
