package page.poli.example.mvc;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.model.Identity;

/** Who the configured API key is: {@code whoami}. */
@RestController
public class IdentityController {

  private final PoliPageClient client;

  public IdentityController(PoliPageClient client) {
    this.client = client;
  }

  @GetMapping("/me")
  public Identity me() {
    return client.auth().whoami();
  }
}
