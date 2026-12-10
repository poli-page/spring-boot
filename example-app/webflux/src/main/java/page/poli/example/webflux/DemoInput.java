package page.poli.example.webflux;

import java.util.Map;
import page.poli.sdk.input.RenderInput;

/**
 * The SDK input of the render demo routes: {@code project}, {@code template} and {@code data.name}
 * come from the query, with these defaults when a parameter is absent.
 */
final class DemoInput {

  static final String PROJECT = "getting-started";
  static final String TEMPLATE = "welcome";
  static final String NAME = "SDK Demo";

  static RenderInput of(String project, String template, String name) {
    return RenderInput.builder()
        .project(project)
        .template(template)
        .data(Map.of("name", name))
        .build();
  }

  private DemoInput() {}
}
