package page.poli.example.webflux;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * Serves the demo explorer: {@code GET /} answers the vendored page under {@code
 * static/poli-demo/}, which reads {@code /demo-manifest.json} (see {@code static/}) for the calls
 * it lists and the code it shows.
 */
@RestController
public class DemoController {

  private static final Resource PAGE = new ClassPathResource("static/poli-demo/index.html");

  @GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE)
  public Mono<Resource> page() {
    return Mono.just(PAGE);
  }
}
