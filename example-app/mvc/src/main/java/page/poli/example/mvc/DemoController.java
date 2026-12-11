package page.poli.example.mvc;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the demo explorer: {@code GET /} answers the vendored page under {@code
 * static/poli-demo/}, which reads {@code /demo-manifest.json} (see {@code static/}) for the calls
 * it lists and the code it shows.
 */
@Controller
public class DemoController {

  @GetMapping("/")
  public String page() {
    return "forward:/poli-demo/index.html";
  }
}
