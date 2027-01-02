# Changelog

All notable changes to `page.poli:poli-page-spring-boot-starter` (and the sibling `-webflux` and `-autoconfigure` artifacts) are documented here. Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); the project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Changed

- Example app: `GET /documents/{id}/thumbnails` takes `shortSide`, the short side of each page in pixels, instead of `width`, which it no longer reads. It sends any integer to the API, which owns its bounds (50 to 2000); it refused a width outside 64 to 1200.
- Requires `page.poli:sdk` 0.33.0 (was 0.17.0), built from the sdk-java commit in `sdk.pin` until it is on Maven Central. The SDK adds the error codes `PROJECT_ROLE_REQUIRED`, `PROJECT_ACCESS_REQUIRES_PRO`, `PROOF_NOT_AVAILABLE`, `PROOF_SIGNING_UNAVAILABLE` and `UNSUPPORTED_FEATURE`, and the document-integrity API (`documents().proof(...)`, `documents().verify(...)`, `documents().verifyBytes(...)`, `documents().verifyFile(...)`).
- **Breaking, from the SDK:** `ThumbnailOptions` no longer has `idempotencyKey` (accessor, builder method and the constructor's last argument). Delete the call: `documents().thumbnails` sends a key of its own, the same on every retry of a call.
- **Breaking, from the SDK:** the `ThumbnailOptions` constructor is now `(shortSide, width, format, quality, pages)`. Use the builder.
- Deprecated, from the SDK: `width` on `ThumbnailOptions` is the former name of `shortSide`. It is still sent, but the API refuses both together. The compiler warns on it: use `shortSide`.
- The example apps' `GET /documents/{id}/thumbnails` no longer asks for a 240 px `png` by default: it sends only the `shortSide` and `format` the query gives, so the API's defaults apply. A value it refuses answers `400` `{code: VALIDATION_ERROR, message, status, requestId}`, and the MVC app's demo page offers `format`.
- Contract tests run against the API contract v0.33.0-dev.3 (contract format 6). Every `impl` case must pass: the skip list is gone, and the tests fail without `POLI_CONTRACT`.
- Contract tests also check each example app's demo manifest against the contract's demo routes, with the group and fields of each, and the repository's copies of the demo kit against the contract's.
- The README and the docs pages no longer hold Java or Kotlin of their own: they link to, or embed, files that the build compiles (the API reference lists most signatures as text). The contract tests also check that the README and the docs name every demo route of the contract.
- The example apps' demo page "Get" call now requests `GET /documents/{id}`, which answers a `302` to the presigned PDF URL, instead of `GET /documents/{id}/raw`, which answers the descriptor.

### Added

- From the SDK: `ThumbnailOptions.shortSide`, the short side of each page in pixels, whatever its orientation.
- From the SDK: `DocumentDescriptor.diagnostics()`, the list of what a render did without failing, each a `Diagnostic` with a `kind`, a `message`, an `elementId` and a `path`. Its kinds include `ignored-attribute` and `ignored-style`, added by the API contract.
- The docs list the two new 403 codes, both surfaced as `PoliPageAuthException` and not retried: `PROJECT_ROLE_REQUIRED` (the caller's role on a restricted project is too low; the body names `requiredRole`) and `PROJECT_ACCESS_REQUIRES_PRO` (project-level access needs the Pro plan). They also say that `IO_ERROR` covers `documents().verifyFile(...)` failing to read the file.
- The docs list the new 422 code `UNSUPPORTED_FEATURE`, on a render, a preview and `documents().thumbnails`: the document uses something the renderer does not support, named in the message. It is surfaced as `PoliPageValidationException` and not retried.
- `PoliPageDocumentModule`: a descriptor's `deleteAfter` is written as the API writes it, with milliseconds (`2026-10-06T09:45:22.000Z`).
- The example apps answer `GET /render/preview`, `GET /documents/{id}/proof`, `GET /documents/{id}/verify` and `GET /me`, and their demo page lists these four calls.

## [0.17.0] - 2026-12-01

Requires `page.poli:sdk` 0.17 (the build declares `page.poli:sdk:0.17.0`) and passes the Poli Page API contract v0.17.0. There are no 0.16 releases of the starters.

### Changed

- Requires `page.poli:sdk` 0.17.0 (was 0.15.0). A later 0.17.x patch can be declared in the application's own build.
- Contract tests run against the API contract v0.17.0. The API now also answers `INVALID_API_KEY` for a revoked key, a deleted environment and a disabled or deleted service account.

### Added

- The docs list the two new API error codes, both surfaced as `PoliPageAuthException` and not retried: `API_KEY_EXPIRED` (401: create a new key in the dashboard and update `POLI_PAGE_API_KEY`) and `PROJECT_OUT_OF_SCOPE` (403: use a key that includes the project).

## [0.15.0] - 2026-11-17

Requires `page.poli:sdk` 0.15 (the build declares `page.poli:sdk:0.15.0`) and passes the Poli Page API contract v0.15.0. There is no 0.14 release of the starters.

### Changed

- Requires `page.poli:sdk` 0.15.0 (was 0.13.0). A later 0.15.x patch can be declared in the application's own build.
- Contract tests run against the API contract v0.15.0 (contract format 2). The `impl` cases the example apps run are unchanged from v0.13.0.

## [0.13.2] - 2026-11-05

Ships the same changes as 0.13.1, listed under 0.13.1 in CHANGELOG.md.

### Fixed
- 0.13.1 was tagged but never reached Maven Central: the release's bundle check expected checksum files for the `.asc` signatures, which Gradle 9.7+ no longer publishes and Maven Central does not require, so it stopped the upload. The check now expects signatures without checksums, and CI checks the bundle on every pull request.

## [0.13.1] - 2026-11-05

Tagged but never published to Maven Central: use 0.13.2.

### Added
- `poli-page.retries.max-retries`: the number of retries after the first attempt (0 to 10), passed to the SDK as `maxRetries`. Env var `POLI_PAGE_RETRIES_MAX_RETRIES`.

### Deprecated
- `poli-page.retries.max-attempts` is renamed `poli-page.retries.max-retries`. It never counted attempts: it was the SDK's `maxRetries`, so `3` made up to 4 attempts. The old property keeps its meaning and works, with a warning in the log and a deprecation entry in the configuration metadata; setting both to different values fails the startup. In `PoliPageProperties.Retries`, `maxRetries` is the new component and `maxAttempts` stays as a deprecated one.

### Fixed
- The health indicator keeps a path prefix of `poli-page.base-url`, as the SDK does: with `https://proxy.example.com/poli/` it probes `https://proxy.example.com/poli/v1/health`. It probed `https://proxy.example.com/v1/health` before, so the status reflected the proxy host, not the API behind it.
- The `poli-page.*` startup validation runs in every app. The autoconfigure module now depends on `spring-boot-starter-validation`; it was a compile-only dependency, so an app without Bean Validation of its own started with out-of-range values (`request-timeout=700s`, `retries.max-attempts=11`) and got javac `-Xlint:classfile` warnings, an error under `-Werror`, when its code used `PoliPageProperties`.

## [0.13.0] - 2026-11-04

First release on Maven Central: `page.poli:poli-page-spring-boot-starter`, `page.poli:poli-page-spring-boot-starter-webflux` and the `page.poli:poli-page-spring-boot-autoconfigure` module they share. It requires `page.poli:sdk` 0.13 and passes the Poli Page API contract v0.13.0. The starters share their major.minor with the Poli Page API, so their first version is 0.13.0; a 0.11.0 was prepared and never published, and neither was the 0.1.0 development line. The Breaking, Removed and Fixed entries below are relative to those development snapshots.

### Added
- `PoliPageAutoConfiguration` registering a `PoliPageClient` `@Bean` from `poli-page.*` properties, `@ConditionalOnMissingBean` so consumers override.
- `PoliPageProperties` record with Jakarta Bean Validation: `api-key` required and not blank, `request-timeout` range (1 s..600 s), `retries.max-attempts` range (0..10), `retries.delay` range (0..30 s). `BindValidationException` on bad input at startup.
- `PoliPageEventBridge` publishing the SDK's `onRetry` / `onError` `Consumer` hooks as `PoliPageRetryEvent` / `PoliPageErrorEvent` (Spring `ApplicationEvent`s). Opt-out via `poli-page.events.enabled=false`.
- `PoliPageHealthIndicator` (Spring Boot Actuator) probing `GET <baseUrl>/v1/health` with a 2 s timeout — never invokes `render(...)` for health. Opt-out via `poli-page.health.enabled=false`.
- `PoliPageMetrics` (Micrometer `MeterBinder`) with three meters: `poli.page.retries.total` (counter, tagged `attempt` + `reason`), `poli.page.retries.delay` (timer, same tags), `poli.page.errors.total` (counter, tagged `code` + `status_class`). Tag cardinality bounded by SDK enum values — safe for Prometheus. Opt-out via `poli-page.metrics.enabled=false`. `status_class` is `4xx` for an API 4xx, `5xx` for any other status (a 5xx, `invalid_response`'s 2xx, a 3xx the SDK does not follow), `network` for `network_error`, `timeout` and `DOWNLOAD_FAILED`, and `local` for any other error with no HTTP status at all (`io_error`, `aborted`, `invalid_options`). There is no `poli.page.client.up` gauge — scrape `/actuator/health` via Prometheus HTTP probe for that signal.
- `poli-page-spring-boot-starter` (MVC) artifact registering `PoliPageResponses` with `bytes` / `stream` / `preview` / `documentRedirect` builders. Correct PDF/HTML headers, an RFC 6266 `Content-Disposition` (see Fixed), `Cache-Control: private, no-store`. `stream(...)` returns `ResponseEntity<StreamingResponseBody>` and owns the SDK `InputStream` lifecycle.
- `poli-page-spring-boot-starter-webflux` artifact registering `PoliPageReactiveResponses` — `Mono<ResponseEntity<byte[]>>` and `Flux<DataBuffer>` helpers bridging `renderAsync()` `CompletableFuture` results to Reactor types. Cancellation propagates back via `Mono.fromFuture(..., suppressCancel=false)`.
- Default error handler, on in both starters (`PoliPageWebMvcExceptionHandler`, `PoliPageWebFluxExceptionHandler`, subclasses of `PoliPageExceptionHandler`): a `@RestControllerAdvice` that answers a `PoliPageException` with the SDK's `toPayload()` as JSON, `{ "code", "message", "status", "requestId" }`, and its status (`503` for `network_error`, `504` for `timeout`, `502` for `invalid_response`), or `500` with `"status": null` when the error has none (as for `aborted` and `io_error`), and logs it (`ERROR` for 5xx or no status, `WARN` otherwise). The `null` fields stay even with `spring.jackson.default-property-inclusion=non_null`. In MVC, PDF headers already on the response are removed first, and an error after part of the PDF was sent is rethrown instead of appending JSON (Tomcat and Jetty close the connection). An advice of your own can delegate to the injected `PoliPageExceptionHandler` and get the same answer. Turn it off with `poli-page.error-handler.enabled=false`, or declare your own `PoliPageExceptionHandler` advice bean.
- `META-INF/spring-configuration-metadata.json` + handcrafted overlay for IntelliJ / VS Code / Eclipse STS auto-completion on `poli-page.*` keys.
- Example apps at `example-app/mvc/` and `example-app/webflux/` demonstrating the SDK through the starters, with an interactive HTML dashboard at `GET /`. They are not published.
- Contract tests: CI runs the `impl` cases of the Poli Page API contract v0.13.0 (`poli-page/api-contract`), `impl.invalid-response` included, against both example apps (`ContractTest`), and Dependabot proposes each new contract version.
- CI matrix: Java 17 / 21 × Spring Boot 3.2 / 3.3 / 3.4 (6 cells). A live API job runs on `main` (and on demand) against the production API with the sandbox key from the `POLI_PAGE_API_KEY` secret, and skips with a notice when the key is absent or not a `pp_sandbox_` key.
- Release workflow: a `vX.Y.Z` tag runs the full build with the API contract, then, after approval on the `maven-central-release` environment, publishes the three modules to Maven Central through the Central Portal and creates the GitHub Release (see `RELEASING.md`). The tag's major.minor must be the pinned API contract's (a stable contract tag on the pinned commit, not the comment next to it, with the same commit pinned in `ci.yml` and `release.yml`) and the required `page.poli:sdk`'s (`.github/scripts/check-release-versions.sh`); the error names both versions.

### Changed
- **Breaking:** environment keys. A key is `pp_{env}_{32 hex}` and selects its environment (`pp_sandbox_…`, `pp_live_…`, `pp_staging_…`). `poli-page.api-key` is still required and must not be blank, but its `(test|live)` prefix check is gone: a key that does not match the SDK contract's full-key regex logs one startup warning that names the expected format and shows no part of the key, not even the `pp_{env}_` prefix, and the app starts anyway; the API decides whether it is valid.
- **Breaking:** requires `page.poli:sdk` 0.13.0 (was `1.0.0-SNAPSHOT`), from Maven Central: environment API keys (`pp_{env}_{32 hex}`), and render inputs are `RenderInput`, with no `version` (templates have no versions). The build no longer reads `mavenLocal()`. A later 0.13.x patch can be declared in the application's own build; the starter pins the version rather than a range (see `RELEASING.md`).
- With SDK 0.13, a 2xx from the API whose body is not JSON (usually from a proxy) is `invalid_response` with the message `Invalid response: HTTP <status> body is not JSON`, which the default error handler answers `502` (with SDK 0.11 it answered the 2xx itself, an error body under a success status); a `renderToFile` that cannot write its file is `io_error` with the message `Failed to write PDF: <target>: <cause>`, answered `500` with `"status": null`; and the PDF download is bounded by `poli-page.request-timeout` (an idle timeout for `pdfStream()`, so for the `stream` helpers too, and for `renderToFile`).
- `poli.page.errors.total`: an error with no HTTP status at all is tagged `status_class="local"` unless it is `network_error`, `timeout` or `DOWNLOAD_FAILED` (`network`), and an error with a status that is not 4xx (`invalid_response`, a 3xx) is `5xx`; the development snapshots tagged every error without a 4xx/5xx status `network`, a full disk (`io_error`) included.
- The live API CI job passes the optional `POLI_PAGE_BASE_URL` secret to the integration test (unset: the SDK default), next to the `pp_sandbox_` key in `POLI_PAGE_API_KEY`.
- README: in MVC a subclass of `PoliPageWebMvcExceptionHandler` overrides the two-argument `handlePoliPageException(ex, response)`; the one-argument override is ignored.
- Example apps (MVC and WebFlux): SDK errors are answered by the starter's default error handler instead of each app's own, which built the body by hand and put `500` in its `status` for an error with no status. `GET /documents/{id}` still answers `302` to the presigned PDF URL.
- Example apps (MVC and WebFlux): render inputs carry no `version`, `POLI_PAGE_BASE_URL` optionally overrides the API URL, and the error demo is `GET /errors/not-found` (template `does-not-exist`, data `{}`, answering `404 TEMPLATE_NOT_FOUND` with its `code`, `status`, `message` and `requestId`), replacing `GET /errors/bad-version`. Each app now tests that contract against a stubbed API.
- `RenderAgainstDevelopApiIT` runs only with a sandbox key (`POLI_PAGE_API_KEY` matching `pp_sandbox_.+`).

### Removed
- **Breaking:** `PoliPageResponses.preview(PreviewResult)` and `PoliPageReactiveResponses.previewFromRender(...)`, with the SDK's render preview. `PoliPageResponses.preview(DocumentPreviewResult)` and `PoliPageReactiveResponses.previewFromDocument(...)` stay.
- The example apps' `GET /render/preview` route and its dashboard button.

### Fixed
- `PoliPageResponses` / `PoliPageReactiveResponses`: the `Content-Disposition` filename is now escaped per RFC 6266 / RFC 9110 (`\` and `"` as quoted-pairs, ASCII fallback included) and stripped of control characters (CR/LF, TAB, DEL, C1). Spring's `ContentDisposition` builder is no longer used: its UTF-8 mode emits an RFC 2047 `=?UTF-8?Q?…?=` fallback with `"` and `\` unescaped, so a crafted filename could break out of the quoted-string. ASCII filenames now get a plain `filename="…"` instead of a Q-encoded one.

### Notes
- Requires Java 17+ and Spring Boot 3.2 or newer (Jakarta namespace only; no `javax.*` fallback).
- WebFlux artifact is opt-in — a single application typically picks one of the two starters, not both.

[Unreleased]: https://github.com/poli-page/spring-boot/compare/v0.17.0...HEAD
[0.17.0]: https://github.com/poli-page/spring-boot/compare/v0.15.0...v0.17.0
[0.15.0]: https://github.com/poli-page/spring-boot/compare/v0.13.2...v0.15.0
[0.13.2]: https://github.com/poli-page/spring-boot/compare/v0.13.1...v0.13.2
[0.13.1]: https://github.com/poli-page/spring-boot/compare/v0.13.0...v0.13.1
[0.13.0]: https://github.com/poli-page/spring-boot/releases/tag/v0.13.0
