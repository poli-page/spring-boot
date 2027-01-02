# Contributing to Poli Page for Spring Boot

Thanks for your interest in improving this starter. This guide covers setup, tests, and conventions.

## Setup

The build resolves every dependency from Maven Central, except the SDK `page.poli:sdk`: it is built from the [sdk-java](https://github.com/poli-page/sdk-java) commit that `sdk.pin` names and installed in your local Maven repository. The first build of a commit needs git and network access; its log is `build/sdk-java.log`. The file `page/poli/sdk/sdk.commit` in that repository records the installed commit and its version: delete it to build the SDK again, for example after installing another build of the same version. The build fails if it asks for another version of `page.poli:sdk` than the pinned commit's.

The tests also need the API contract that `api-contract.pin` names (see [Contract tests](#contract-tests)). Fetch it once, from the repository root, and keep `POLI_CONTRACT` set in your shell:

```bash
mkdir -p build
curl -fsSL -o build/contract.json "https://raw.githubusercontent.com/poli-page/api-contract/$(cut -d' ' -f1 api-contract.pin)/contract.json"
export POLI_CONTRACT="$PWD/build/contract.json"
```

Set `POLI_PAGE_API_KEY` to a sandbox key before running integration tests:

```bash
export POLI_PAGE_API_KEY=pp_sandbox_…
```

## Tests

Unit tests across all modules (with `POLI_CONTRACT` set, see [Setup](#setup)):

```bash
./gradlew --no-daemon test
```

Per-module:

```bash
./gradlew --no-daemon :poli-page-spring-boot-autoconfigure:test
./gradlew --no-daemon :poli-page-spring-boot-starter:test
./gradlew --no-daemon :poli-page-spring-boot-starter-webflux:test
```

### Contract tests

`ContractTest` in each example app runs the `impl` cases of the [Poli Page API contract](https://github.com/poli-page/api-contract) against that app: a local server plays the API, the app's SDK points at it through `poli-page.base-url`, and the test compares the app's answer and the SDK's requests with each case. CI runs them against the contract version pinned in `api-contract.pin`. Locally, with `POLI_CONTRACT` set as in [Setup](#setup) (or pointing at another `contract.json`):

```bash
./gradlew --no-daemon :example-app:mvc:test :example-app:webflux:test
```

Every `impl` case must pass, and there is no skip list. Without `POLI_CONTRACT` the two tests fail, so `./gradlew test` and `./gradlew build` need it too.

`ContractTest` also checks the app's `demo-manifest.json`: its calls must be the contract's demo routes (`implDemo`, the file helper's route and `GET /errors/not-found`), none missing and none extra, each with the contract's `group` and `fields`. It also fails unless every `poli-demo/` directory that git tracks holds the files of the contract repository's `demo-kit/`: copy that directory whole, never edit a copy. The check is the contract repository's `check-consumer.py manifest`, downloaded at the commit `api-contract.pin` names. These tests, and `ContractSuiteTest` in `poli-page-spring-boot-autoconfigure`, therefore also need `curl`, `python3`, `git` and access to `raw.githubusercontent.com` and github.com.

The MVC app's `ContractTest` also runs `check-consumer.py docs`: the README and the docs must name every demo route of the contract (`implDemo`), `POST /render/file` and `GET /errors/not-found`, and the CHANGELOG needs an "Unreleased" entry naming the contract version when the pin has moved since the last release. A version section that has no tag yet counts too, so a release commit, with its empty `## [Unreleased]`, passes. The check reads the git history, so the test needs `git` and fetches the full history of a shallow clone. `check-consumer.py pins`, run beside it, checks that the pin's label tags the pinned commit on the contract mirror and that the sdk-java commit in `sdk.pin` pins the same contract, so it needs access to github.com.

### Docs snippets

The README and the docs pages hold no Java or Kotlin of their own. A page embeds a file, or the lines of it between `// #region name` and `// #endregion name`, with Starlight's `<Code>` component and `docs/src/snippet.js`. Code that only the docs need goes in `example-app/<mvc|webflux>/src/snippets/java`, which the tests compile. The testing page's snippets are compiled there too, not run, and `InvoiceControllerTest` only with Spring Boot 3.4 or later (`-PspringBootVersion=3.4.+`). `DocsSnippetsTest` checks the fences, the embedded files and regions, and the README's links. The exception is `reference/api.mdx`: it lists most signatures as inline code, which nothing checks, so update it by hand when a public signature changes.

### Integration tests

Integration tests run only when `POLI_PAGE_API_KEY` is a sandbox key (`pp_sandbox_…`). They are skipped when it is unset, so PR contributors without a key can still get a green local run, and when it belongs to any other environment, so they never render into a counted one.

They call the SDK default API, or the one in `POLI_PAGE_BASE_URL` when that is set. The live API CI job reads both from repository secrets: `POLI_PAGE_API_KEY` (a `pp_sandbox_` key) and the optional `POLI_PAGE_BASE_URL` (unset: the SDK default).

## Lint, format, build

```bash
./gradlew --no-daemon spotlessCheck    # google-java-format compliance
./gradlew --no-daemon spotlessApply    # auto-format
./gradlew --no-daemon build            # spotless + compile + test (needs POLI_CONTRACT) + assemble
```

CI matrix: Java 17 / 21 × Spring Boot 3.2.+ / 3.3.+ / 3.4.+ (6 cells). All must be green before merge.

`./gradlew build` also writes one JaCoCo XML report per module (`<module>/build/reports/jacoco/test/jacocoTestReport.xml`). The Java 21 / Spring Boot 3.4.+ cell uploads the three published modules' reports to Codecov. CodeQL scans the Java code on every PR, on `main` and weekly.

## Documentation

The docs site at <https://poli-page.github.io/spring-boot/> is an Astro Starlight site in `docs/`, on the integration profile of the shared `sdk-docs-preset` (vendored under `docs/src/preset/`). Pages are MDX files in `docs/src/content/docs/`; the build lints their shape. To build it locally:

```bash
cd docs
npm ci
npm run build    # docs/dist/index.html
```

The `Docs` workflow deploys it to GitHub Pages on a push to `main` that touches `docs/`. Keep the pages in step with the code: the `poli-page.*` property names and defaults, bean names and helper signatures come from the autoconfigure and starter modules.

## Pull requests

- [Conventional Commits](https://www.conventionalcommits.org/): `feat:`, `fix:`, `docs:`, `chore:`, `refactor:`, `test:`.
- One concern per PR, reviewable in under 30 minutes.
- PR description: what changed, why, how it was tested.
- CI must be green on all 6 matrix cells before merge.

## Releasing

Releases are cut from a `vX.Y.Z` tag and published to Maven Central after a maintainer approves them. See [RELEASING.md](RELEASING.md).

## Reporting issues

Open an issue at [github.com/poli-page/spring-boot/issues](https://github.com/poli-page/spring-boot/issues) with:

- The Spring Boot version and Java version you're on
- A minimal reproducer (a snippet of `application.yml` + a stripped-down controller is usually enough)
- For runtime failures, the relevant stack trace and the `requestId` from the `PoliPageException` if one was thrown

For security-sensitive reports, email security@poli.page instead of opening a public issue.

## License

By contributing, you agree your contributions will be licensed under the [MIT License](LICENSE).
