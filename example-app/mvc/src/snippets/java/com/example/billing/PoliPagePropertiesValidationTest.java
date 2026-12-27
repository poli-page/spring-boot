package com.example.billing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.spring.PoliPageAutoConfiguration;

class PoliPagePropertiesValidationTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(PoliPageAutoConfiguration.class));

  @Test
  void rejectsBlankKey() {
    runner.withPropertyValues("poli-page.api-key=").run(context -> assertThat(context).hasFailed());
  }

  @Test
  void acceptsValidKey() {
    runner
        .withPropertyValues("poli-page.api-key=pp_sandbox_0123456789abcdef0123456789abcdef")
        .run(context -> assertThat(context).hasNotFailed().hasSingleBean(PoliPageClient.class));
  }
}
