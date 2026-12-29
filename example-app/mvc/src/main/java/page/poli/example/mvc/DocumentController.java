package page.poli.example.mvc;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.List;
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
import page.poli.sdk.model.DocumentPreviewResult;
import page.poli.sdk.model.DocumentProofResult;
import page.poli.sdk.model.Thumbnail;
import page.poli.sdk.model.ThumbnailFormat;
import page.poli.sdk.model.ThumbnailOptions;
import page.poli.sdk.model.VerifyResult;
import page.poli.sdk.spring.web.PoliPageResponses;

/** Demo steps 4, 5, 6, 7, 8 — store, get, thumbnails, preview, delete. */
@RestController
@RequestMapping("/documents")
public class DocumentController {

  private static final int MIN_WIDTH = 64;
  private static final int MAX_WIDTH = 1200;

  private final PoliPageClient client;
  private final PoliPageResponses responses;

  public DocumentController(PoliPageClient client, PoliPageResponses responses) {
    this.client = client;
    this.responses = responses;
  }

  @PostMapping
  public StoredDocument create(
      @RequestParam(defaultValue = DemoInput.DEFAULT_PROJECT) String project,
      @RequestParam(defaultValue = DemoInput.DEFAULT_TEMPLATE) String template,
      @RequestParam(defaultValue = DemoInput.DEFAULT_NAME) String name) {
    DocumentDescriptor doc = client.render().document(DemoInput.of(project, template, name));
    return new StoredDocument(doc.documentId(), doc);
  }

  /**
   * The store route's answer: the descriptor's own fields, plus {@code id} (its {@code documentId})
   * under the name the demo page keys the stored document on.
   */
  public record StoredDocument(String id, @JsonUnwrapped DocumentDescriptor descriptor) {}

  // #region redirect
  @GetMapping("/{id}")
  public ResponseEntity<Void> getRedirect(@PathVariable String id) {
    DocumentDescriptor doc = client.documents().get(id);
    return responses.documentRedirect(doc);
  }

  // #endregion redirect

  @GetMapping("/{id}/raw")
  public DocumentDescriptor getRaw(@PathVariable String id) {
    return client.documents().get(id);
  }

  /**
   * Optional {@code width} ({@value #MIN_WIDTH} to {@value #MAX_WIDTH}) and {@code format} ({@code
   * png}, {@code jpeg} or {@code webp}); one left out or empty is not sent, so the API's default
   * applies. Anything else answers 400 {@code VALIDATION_ERROR}.
   */
  @GetMapping("/{id}/thumbnails")
  public ResponseEntity<?> thumbnails(
      @PathVariable String id,
      @RequestParam(defaultValue = "") String width,
      @RequestParam(defaultValue = "") String format) {
    Integer w = null;
    if (!width.isEmpty()) {
      try {
        w = Integer.valueOf(width);
      } catch (NumberFormatException e) {
        return badRequest("width must be an integer");
      }
      if (w < MIN_WIDTH || w > MAX_WIDTH) {
        return badRequest("width must be an integer from " + MIN_WIDTH + " to " + MAX_WIDTH);
      }
    }
    ThumbnailFormat f = null;
    if (!format.isEmpty()) {
      f =
          switch (format) {
            case "png" -> ThumbnailFormat.PNG;
            case "jpeg" -> ThumbnailFormat.JPEG;
            case "webp" -> ThumbnailFormat.WEBP;
            default -> null;
          };
      if (f == null) {
        return badRequest("format must be png, jpeg or webp");
      }
    }
    ThumbnailOptions.Builder options = ThumbnailOptions.builder();
    if (w != null) options.width(w);
    if (f != null) options.format(f);
    List<Thumbnail> thumbnails = client.documents().thumbnails(id, options.build());
    return ResponseEntity.ok(thumbnails);
  }

  private static ResponseEntity<ErrorPayload> badRequest(String message) {
    return ResponseEntity.badRequest()
        .body(new ErrorPayload("VALIDATION_ERROR", message, 400, null));
  }

  // #region preview
  @GetMapping("/{id}/preview")
  public ResponseEntity<String> preview(@PathVariable String id) {
    DocumentPreviewResult preview = client.documents().preview(id);
    return responses.preview(preview);
  }

  // #endregion preview

  @GetMapping("/{id}/proof")
  public DocumentProofResult proof(@PathVariable String id) {
    return client.documents().proof(id);
  }

  /** Looks up the stored document's own hash: which documents hold the same file. */
  @GetMapping("/{id}/verify")
  public VerifyResult verify(@PathVariable String id) {
    DocumentDescriptor doc = client.documents().get(id);
    return client.documents().verify(doc.sha256());
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<Void> delete(@PathVariable String id) {
    client.documents().delete(id);
    return ResponseEntity.noContent().build();
  }
}
