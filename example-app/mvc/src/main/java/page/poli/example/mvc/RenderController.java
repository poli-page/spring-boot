package page.poli.example.mvc;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.spring.web.PoliPageResponses;

/**
 * Demo steps 1, 2, 3 — render PDF (bytes), streamed, and render-to-file. Each route reads the
 * optional {@code project}, {@code template} and {@code name} query parameters (see {@link
 * DemoInput}).
 */
@RestController
@RequestMapping("/render")
public class RenderController {

  private final PoliPageClient client;
  private final PoliPageResponses responses;
  private final Path outputPath;

  public RenderController(PoliPageClient client, PoliPageResponses responses) {
    this.client = client;
    this.responses = responses;
    this.outputPath = outputPath(Path.of("").toAbsolutePath());
  }

  // #region pdf
  @GetMapping("/pdf")
  public ResponseEntity<byte[]> pdf(
      @RequestParam(defaultValue = DemoInput.DEFAULT_PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.DEFAULT_TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.DEFAULT_NAME) String name) {
    byte[] pdf = client.render().pdf(DemoInput.of(project, template, name));
    return responses.bytes(pdf, "welcome.pdf", true);
  }

  // #endregion pdf

  // #region stream
  @GetMapping("/stream")
  public ResponseEntity<StreamingResponseBody> stream(
      @RequestParam(defaultValue = DemoInput.DEFAULT_PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.DEFAULT_TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.DEFAULT_NAME) String name) {
    InputStream s = client.render().pdfStream(DemoInput.of(project, template, name));
    return responses.stream(s, "welcome.pdf", true);
  }

  // #endregion stream

  @GetMapping("/preview")
  public ResponseEntity<String> preview(
      @RequestParam(defaultValue = DemoInput.DEFAULT_PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.DEFAULT_TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.DEFAULT_NAME) String name) {
    return responses.preview(client.render().preview(DemoInput.of(project, template, name)));
  }

  /** Demo step 3 — {@code PoliPageClient.renderToFile} streams the PDF straight to disk. */
  @PostMapping("/file")
  public RenderFileResult file(
      @RequestParam(defaultValue = DemoInput.DEFAULT_PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.DEFAULT_TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.DEFAULT_NAME) String name)
      throws IOException {
    Files.createDirectories(outputPath.getParent());
    client.renderToFile(DemoInput.of(project, template, name), outputPath);
    return new RenderFileResult(outputPath.toString(), Files.size(outputPath));
  }

  /**
   * The file {@link #file} writes: {@code example-app/output/welcome.pdf} under the project root,
   * the nearest folder at or above {@code workingDirectory} holding {@code settings.gradle.kts}
   * ({@code bootRun} runs from the module folder). Without one, under {@code workingDirectory}.
   */
  static Path outputPath(Path workingDirectory) {
    Path root = workingDirectory;
    for (Path dir = workingDirectory; dir != null; dir = dir.getParent()) {
      if (Files.exists(dir.resolve("settings.gradle.kts"))) {
        root = dir;
        break;
      }
    }
    return root.resolve(Path.of("example-app", "output", "welcome.pdf"));
  }

  /** Response payload for {@link #file}. Serialized by Jackson as camelCase JSON. */
  public record RenderFileResult(String path, long sizeBytes) {}
}
