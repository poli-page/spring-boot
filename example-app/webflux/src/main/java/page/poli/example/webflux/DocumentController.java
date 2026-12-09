package page.poli.example.webflux;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.model.DocumentDescriptor;
import page.poli.sdk.model.ThumbnailFormat;
import page.poli.sdk.model.ThumbnailOptions;
import page.poli.sdk.spring.reactive.PoliPageReactiveResponses;
import reactor.core.publisher.Mono;

/** Demo steps 4–8 — reactive document lifecycle. */
@RestController
@RequestMapping("/documents")
public class DocumentController {

  private static final int MIN_WIDTH = 64;
  private static final int MAX_WIDTH = 1200;

  private final PoliPageClient client;
  private final PoliPageReactiveResponses responses;

  public DocumentController(PoliPageClient client, PoliPageReactiveResponses responses) {
    this.client = client;
    this.responses = responses;
  }

  @PostMapping
  public Mono<DocumentDescriptor> create(
      @RequestParam(defaultValue = DemoInput.PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.NAME) String name) {
    return Mono.fromFuture(client.renderAsync().document(DemoInput.of(project, template, name)));
  }

  @GetMapping("/{id}")
  public Mono<ResponseEntity<Void>> redirect(@PathVariable String id) {
    CompletableFuture<DocumentDescriptor> f = client.documentsAsync().get(id);
    return responses.documentRedirect(f);
  }

  @GetMapping("/{id}/raw")
  public Mono<DocumentDescriptor> raw(@PathVariable String id) {
    return Mono.fromFuture(client.documentsAsync().get(id));
  }

  @GetMapping("/{id}/thumbnails")
  public Mono<ResponseEntity<?>> thumbnails(
      @PathVariable String id,
      @RequestParam(defaultValue = "240") String width,
      @RequestParam(defaultValue = "png") String format) {
    Integer w = parseWidth(width);
    ThumbnailFormat f = parseFormat(format);
    if (w == null) {
      return invalid("width must be an integer from " + MIN_WIDTH + " to " + MAX_WIDTH);
    }
    if (f == null) {
      return invalid("format must be one of png, jpeg, webp");
    }
    return Mono.fromFuture(
            client
                .documentsAsync()
                .thumbnails(id, ThumbnailOptions.builder().width(w).format(f).build()))
        .map(ResponseEntity::ok);
  }

  private static Integer parseWidth(String width) {
    try {
      int w = Integer.parseInt(width);
      return w >= MIN_WIDTH && w <= MAX_WIDTH ? w : null;
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static ThumbnailFormat parseFormat(String format) {
    for (ThumbnailFormat f : ThumbnailFormat.values()) {
      if (f.wireValue().equals(format)) {
        return f;
      }
    }
    return null;
  }

  private static Mono<ResponseEntity<?>> invalid(String message) {
    return Mono.just(
        ResponseEntity.badRequest()
            .body(Map.of("code", "INVALID_PARAMETER", "status", 400, "message", message)));
  }

  @GetMapping("/{id}/preview")
  public Mono<ResponseEntity<String>> preview(@PathVariable String id) {
    return responses.previewFromDocument(client.documentsAsync().preview(id));
  }

  @DeleteMapping("/{id}")
  public Mono<ResponseEntity<Void>> delete(@PathVariable String id) {
    return Mono.fromFuture(client.documentsAsync().delete(id))
        .thenReturn(ResponseEntity.<Void>noContent().build());
  }
}
