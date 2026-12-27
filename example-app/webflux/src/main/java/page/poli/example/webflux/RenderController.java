package page.poli.example.webflux;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.spring.reactive.PoliPageReactiveResponses;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Demo steps 1, 2, 3 — reactive variants of the MVC sibling. */
@RestController
@RequestMapping("/render")
public class RenderController {

  private final PoliPageClient client;
  private final PoliPageReactiveResponses responses;
  private final Path outputPath;

  public RenderController(
      PoliPageClient client,
      PoliPageReactiveResponses responses,
      @Value("${example.output-file:}") String outputFile) {
    this.client = client;
    this.responses = responses;
    this.outputPath =
        outputFile.isBlank() ? outputPath(Path.of("")) : Path.of(outputFile).toAbsolutePath();
  }

  // #region pdf
  @GetMapping("/pdf")
  public Mono<ResponseEntity<byte[]>> pdf(
      @RequestParam(defaultValue = DemoInput.PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.NAME) String name) {
    CompletableFuture<byte[]> f = client.renderAsync().pdf(DemoInput.of(project, template, name));
    return responses.bytes(f, "welcome.pdf", true);
  }

  // #endregion pdf

  // #region stream
  @GetMapping("/stream")
  public Mono<ResponseEntity<Flux<DataBuffer>>> stream(
      @RequestParam(defaultValue = DemoInput.PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.NAME) String name) {
    CompletableFuture<InputStream> f =
        client.renderAsync().pdfStream(DemoInput.of(project, template, name));
    return responses.stream(f, "welcome.pdf", true);
  }

  // #endregion stream

  @GetMapping("/preview")
  public Mono<ResponseEntity<String>> preview(
      @RequestParam(defaultValue = DemoInput.PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.NAME) String name) {
    return responses.previewFromDocument(
        client.renderAsync().preview(DemoInput.of(project, template, name)));
  }

  /** Demo step 3 — reactive {@code renderToFileAsync} streams the PDF straight to disk. */
  @PostMapping("/file")
  public Mono<ResponseEntity<RenderFileResult>> file(
      @RequestParam(defaultValue = DemoInput.PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.NAME) String name)
      throws IOException {
    Files.createDirectories(outputPath.getParent());
    CompletableFuture<Void> f =
        client.renderToFileAsync(DemoInput.of(project, template, name), outputPath);
    return Mono.fromFuture(f)
        .then(Mono.fromCallable(() -> Files.size(outputPath)))
        .map(
            size ->
                ResponseEntity.ok(
                    new RenderFileResult(outputPath.toAbsolutePath().toString(), size)));
  }

  /**
   * The demo's output file, {@code example-app/output/welcome.pdf} under the project root: {@code
   * bootRun} runs from the module folder, so a path relative to the working directory would land in
   * {@code example-app/webflux/example-app/output}. The root is the nearest folder, from {@code
   * workingDirectory} up, holding {@code settings.gradle.kts}; without one, {@code
   * workingDirectory} itself.
   */
  static Path outputPath(Path workingDirectory) {
    Path start = workingDirectory.toAbsolutePath();
    Path root = start;
    for (Path dir = start; dir != null; dir = dir.getParent()) {
      if (Files.exists(dir.resolve("settings.gradle.kts"))) {
        root = dir;
        break;
      }
    }
    return root.resolve("example-app").resolve("output").resolve("welcome.pdf");
  }

  /**
   * Response payload for {@link #file(String, String, String)}. Serialized by Jackson as camelCase
   * JSON.
   */
  public record RenderFileResult(String path, long sizeBytes) {}
}
