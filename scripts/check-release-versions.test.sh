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

# run_case <name> <expected: pass|fail> <settings content> <autoconfigure build content>
run_case() {
    local name="$1" expected="$2" settings="$3" build="$4" repo status
    n=$((n + 1))
    repo="$WORK/repo$n"
    mkdir -p "$repo/lib"
    printf '%s\n' "$settings" >"$repo/settings.gradle.kts"
    printf '%s\n' "$build" >"$repo/lib/build.gradle.kts"
    git -C "$repo" init -q
    git -C "$repo" add -A
    ROOT="$repo" MAVEN_REPOSITORY="file://$WORK/registry" bash "$SCRIPT" >"$WORK/out" 2>&1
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

[ "$failures" -eq 0 ] || { echo "$failures of $n cases failed"; exit 1; }
echo "all $n cases passed"
