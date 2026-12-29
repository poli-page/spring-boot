package page.poli.example.webflux;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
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
import page.poli.sdk.exception.ErrorPayload;
import page.poli.sdk.model.DocumentDescriptor;
import page.poli.sdk.model.DocumentProofResult;
import page.poli.sdk.model.ThumbnailFormat;
import page.poli.sdk.model.ThumbnailOptions;
import page.poli.sdk.model.VerifyResult;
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
  public Mono<StoredDocument> create(
      @RequestParam(defaultValue = DemoInput.PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.NAME) String name) {
    CompletableFuture<DocumentDescriptor> f =
        client.renderAsync().document(DemoInput.of(project, template, name));
    return Mono.fromFuture(f).map(doc -> new StoredDocument(doc.documentId(), doc));
  }

  /**
   * The store route's answer: the descriptor's own fields, plus {@code id} (its {@code documentId})
   * under the name the demo page keys the stored document on.
   */
  public record StoredDocument(String id, @JsonUnwrapped DocumentDescriptor descriptor) {}

  // #region redirect
  @GetMapping("/{id}")
  public Mono<ResponseEntity<Void>> redirect(@PathVariable String id) {
    CompletableFuture<DocumentDescriptor> f = client.documentsAsync().get(id);
    return responses.documentRedirect(f);
  }

  // #endregion redirect

  @GetMapping("/{id}/raw")
  public Mono<DocumentDescriptor> raw(@PathVariable String id) {
    return Mono.fromFuture(client.documentsAsync().get(id));
  }

  /**
   * Optional {@code width} ({@value #MIN_WIDTH} to {@value #MAX_WIDTH}) and {@code format} ({@code
   * png}, {@code jpeg} or {@code webp}); one left out or empty is not sent, so the API's default
   * applies. Anything else answers 400 {@code VALIDATION_ERROR}.
   */
  @GetMapping("/{id}/thumbnails")
  public Mono<ResponseEntity<?>> thumbnails(
      @PathVariable String id,
      @RequestParam(defaultValue = "") String width,
      @RequestParam(defaultValue = "") String format) {
    Integer w = null;
    if (!width.isEmpty()) {
      try {
        w = Integer.valueOf(width);
      } catch (NumberFormatException e) {
        return invalid("width must be an integer");
      }
      if (w < MIN_WIDTH || w > MAX_WIDTH) {
        return invalid("width must be an integer from " + MIN_WIDTH + " to " + MAX_WIDTH);
      }
    }
    ThumbnailFormat f = null;
    if (!format.isEmpty()) {
      f = parseFormat(format);
      if (f == null) {
        return invalid("format must be png, jpeg or webp");
      }
    }
    ThumbnailOptions.Builder options = ThumbnailOptions.builder();
    if (w != null) options.width(w);
    if (f != null) options.format(f);
    return Mono.fromFuture(client.documentsAsync().thumbnails(id, options.build()))
        .map(ResponseEntity::ok);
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
        ResponseEntity.badRequest().body(new ErrorPayload("VALIDATION_ERROR", message, 400, null)));
  }

  // #region preview
  @GetMapping("/{id}/preview")
  public Mono<ResponseEntity<String>> preview(@PathVariable String id) {
    return responses.previewFromDocument(client.documentsAsync().preview(id));
  }

  // #endregion preview

  @GetMapping("/{id}/proof")
  public Mono<DocumentProofResult> proof(@PathVariable String id) {
    return Mono.fromFuture(client.documentsAsync().proof(id));
  }

  /** Looks up the stored document's own hash: which documents hold the same file. */
  @GetMapping("/{id}/verify")
  public Mono<VerifyResult> verify(@PathVariable String id) {
    return Mono.fromFuture(client.documentsAsync().get(id))
        .flatMap(doc -> Mono.fromFuture(client.documentsAsync().verify(doc.sha256())));
  }

  @DeleteMapping("/{id}")
  public Mono<ResponseEntity<Void>> delete(@PathVariable String id) {
    return Mono.fromFuture(client.documentsAsync().delete(id))
        .thenReturn(ResponseEntity.<Void>noContent().build());
  }
}
