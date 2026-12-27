package page.poli.example.mvc;

import java.util.Map;
import page.poli.sdk.input.RenderInput;

/**
 * The render input the demo routes share: the {@code project}, {@code template} and {@code name}
 * query parameters, each defaulting to the {@code getting-started} / {@code welcome} / {@code SDK
 * Demo} document when absent.
 */
final class DemoInput {

  static final String DEFAULT_PROJECT = "getting-started";
  static final String DEFAULT_TEMPLATE = "welcome";
  static final String DEFAULT_NAME = "SDK Demo";

  // #region input
  static RenderInput of(String project, String template, String name) {
    return RenderInput.builder()
        .project(project)
        .template(template)
        .data(Map.of("name", name))
        .build();
  }

  // #endregion input

  private DemoInput() {}
}
