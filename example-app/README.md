# Example apps

Two runnable Spring Boot apps that demonstrate every Poli Page SDK method through the starter:

| App | Stack | Default port | Run |
|---|---|---|---|
| [`mvc/`](mvc/) | Spring MVC (servlet) | `8080` | `./gradlew :example-app:mvc:bootRun` |
| [`webflux/`](webflux/) | Spring WebFlux (reactive) | `8081` | `./gradlew :example-app:webflux:bootRun` |

Both expose the same routes (the one difference in the answers: `POST /documents` also returns `id` in both apps, the key the demo page reads) — the only difference is whether controllers return `ResponseEntity<…>` (MVC) or `Mono<ResponseEntity<…>>` / `Flux<DataBuffer>` (WebFlux). Read them side-by-side to see how the two stacks line up. Both take the query parameters described under [Query parameters](#query-parameters).

## Prerequisites

- Java 17+
- A Poli Page sandbox API key (`pp_sandbox_…`) — get one at [poli.page/dashboard/keys](https://poli.page/dashboard/keys)

## Running

```bash
export POLI_PAGE_API_KEY=pp_sandbox_…
# optional: export POLI_PAGE_BASE_URL=https://…   (defaults to the SDK's https://api.poli.page)
./gradlew :example-app:mvc:bootRun         # MVC, http://localhost:8080
./gradlew :example-app:webflux:bootRun     # WebFlux, http://localhost:8081
```

Both render the `getting-started` project's `welcome` template, which every organization has in `sandbox`; the key selects the environment and the input carries no version.

Open the URL in a browser. Both apps serve the shared Poli Page demo explorer: pick a call, edit its fields, run it, and see the SDK call it makes (the handler's own code, listed in `static/demo-manifest.json` and checked by `DemoTest`) and its result. Calls that need a stored document stay locked until you run "Store". The MVC page offers `width` for thumbnails but not `format`, because the kit labels its default `jpeg` while the route defaults to `png`; pass `?format=` by hand. The calls:

1. **Render PDF (bytes)** — `GET /render/pdf`
2. **Render PDF (streamed)** — `GET /render/stream`
3. **Render to file** — invoked by `--render-to-file=PATH` at app start (see below)
4. **Store a document** — `POST /documents` returns the descriptor plus `id` (equal to `documentId`, the key the demo page stores the document on)
5. **Fetch a document** — `GET /documents/{id}` answers a 302 redirect to the presigned PDF (the demo page's "Get"); `GET /documents/{id}/raw` answers the descriptor
6. **Thumbnails** — `GET /documents/{id}/thumbnails` returns base64 page thumbnails
7. **Stored preview** — `GET /documents/{id}/preview`
8. **Delete** — `DELETE /documents/{id}` returns 204
9. **Error surface** — `GET /errors/not-found` renders `getting-started` with template `does-not-exist` and data `{}`, and answers `404` with the typed exception JSON: `code` (`TEMPLATE_NOT_FOUND`), `status`, `message` and `requestId`

The demo page and the API contract tests also call `GET /render/preview` (HTML preview of the same input), `GET /documents/{id}/proof`, `GET /documents/{id}/verify` (the documents that hold the same file as this one) and `GET /me` (who the API key is).

## Query parameters

In both apps the render routes (`GET /render/pdf`, `GET /render/stream`, `GET /render/preview`, `POST /render/file`) and `POST /documents` take three optional query parameters:

| Parameter | Default |
|---|---|
| `project` | `getting-started` |
| `template` | `welcome` |
| `name` | `SDK Demo` (sent as `data.name`) |

An unknown template answers the `404` `TEMPLATE_NOT_FOUND` payload. The download name stays `welcome.pdf` whatever the template, and `POST /render/file` writes `example-app/output/welcome.pdf` under the project root, wherever `bootRun` starts; the WebFlux app also accepts the `example.output-file` property to write somewhere else.

`GET /documents/{id}/thumbnails` takes `width` (64 to 1200, default 240) and `format` (`png`, `jpeg` or `webp`, default `png`; the demo page labels its empty format "default (jpeg)", but leaving it empty sends nothing, so the route answers png). A value outside those answers `400` with a JSON body: `{code: INVALID_PARAMETER, status, message}` in the WebFlux app, `{status, parameter, message}` in the MVC app.

```bash
curl -o ada.pdf 'http://localhost:8080/render/pdf?name=Ada'
curl -s "http://localhost:8081/documents/$DOC/thumbnails?width=400&format=webp" | jq '.[0].contentType'
```

## Render-to-file demo (step 3)

The `RenderToFileRunner` (`ApplicationRunner`) writes a PDF on startup when the app is launched with `--render-to-file=PATH`:

```bash
./gradlew :example-app:mvc:bootRun --args='--render-to-file=./welcome.pdf'
```

The MVC variant calls `client.renderToFile(input, path)` (blocking); the WebFlux variant calls `client.renderToFileAsync(input, path).join()`.

## Direct curl examples

```bash
# Stream a PDF
curl -o welcome.pdf http://localhost:8080/render/pdf

# Document lifecycle
DOC=$(curl -s -X POST http://localhost:8080/documents | jq -r .documentId)
curl -s http://localhost:8080/documents/$DOC/raw | jq
curl -s http://localhost:8080/documents/$DOC/thumbnails | jq '.[0] | {page, width, contentType}'
curl -i http://localhost:8080/documents/$DOC                # 302 to presigned URL
curl -X DELETE -i http://localhost:8080/documents/$DOC      # 204

# Error surface
curl -s http://localhost:8080/errors/not-found | jq           # 404 TEMPLATE_NOT_FOUND
```

`GET /errors/not-found` has no try/catch: the starter's default error handler answers the SDK error's `toPayload()` (`code`, `message`, `status`, `requestId`) with its status. The same handler answers `503` when the API cannot be reached (`network_error`), `502` when a 2xx answer is not JSON (`invalid_response`), and the API's last error after the retries.

## What's not here (and why)

- **Few tests**: this is a demo app, not a tested artifact. Test coverage lives in the starter modules; each app tests its `GET /errors/not-found` answer against a stubbed API, runs the API contract's `impl` cases and checks its demo manifest against the contract (`ContractTest`, see [CONTRIBUTING.md](../CONTRIBUTING.md#contract-tests)). The MVC app also tests its query parameters (`DemoTest`), that the README and the docs name the contract's demo routes (`ContractTest`), and the snippets they embed (`DocsSnippetsTest`).
- **Snippets are not part of the apps**: the classes under `src/snippets/java` are the ones the README and the docs show. The tests compile them; no jar holds them. The pages also embed the regions marked `// #region` in the apps' sources.
- **No deployment manifest** (Dockerfile, Kubernetes YAML): the example is meant for local exploration.
- **No security**: the endpoints are wide open — production apps would gate them behind their normal auth layer.
