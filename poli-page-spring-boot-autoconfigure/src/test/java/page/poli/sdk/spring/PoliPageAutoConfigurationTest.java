package page.poli.sdk.spring;

import static org.assertj.core.api.Assertions.assertThat;
import static page.poli.sdk.spring.TestKeys.SANDBOX_KEY;
import static page.poli.sdk.spring.TestKeys.SECRET;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.spring.actuator.PoliPageHealthIndicator;
import page.poli.sdk.spring.metrics.PoliPageMetrics;

@ExtendWith(OutputCaptureExtension.class)
class PoliPageAutoConfigurationTest {

  private static final String ENV_20 = "a1234567890123456789";
  private static final String ENV_21 = ENV_20 + "0";
  private static final String NOT_A_KEY_WARNING =
      "Poli Page API key does not match the expected format "
          + "pp_{environment}_{32 lowercase hex characters}; "
          + "starting anyway, the API decides whether it is valid.";
  private static final Pattern ENV_PREFIX = Pattern.compile("pp_([^_]*)_");
  private static final int MIN_CHECKED_ENV_LENGTH = 3;

  private final Logger logger = (Logger) LoggerFactory.getLogger(PoliPageAutoConfiguration.class);
  private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
  private @Nullable Level savedLevel;

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          // Drop systemEnvironment so POLI_PAGE_* vars set on the host (CI runners,
          // contributors' shells) can't bind to poli-page.* via relaxed binding and
          // leak into the assertions below — notably doesNotFireWithoutApiKey().
          .withInitializer(
              ctx ->
                  ctx.getEnvironment()
                      .getPropertySources()
                      .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
          .withConfiguration(AutoConfigurations.of(PoliPageAutoConfiguration.class));

  // At TRACE, so that a key logged at any level reaches the assertions.
  @BeforeEach
  void captureLogs() {
    savedLevel = logger.getLevel();
    logger.setLevel(Level.TRACE);
    logs.start();
    logger.addAppender(logs);
  }

  @AfterEach
  void releaseLogs() {
    logger.detachAppender(logs);
    logger.setLevel(savedLevel);
  }

  @Test
  void registersClientBeanWithMinimalProperties() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context).hasSingleBean(PoliPageClient.class);
            });
  }

  @Test
  void userDefinedClientBeanWins() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY)
        .withUserConfiguration(UserClientConfig.class)
        .run(
            context -> {
              assertThat(context).hasSingleBean(PoliPageClient.class);
              PoliPageClient client = context.getBean(PoliPageClient.class);
              assertThat(client).isSameAs(UserClientConfig.STUB);
            });
  }

  @Test
  void doesNotFireWithoutApiKey() {
    runner.run(context -> assertThat(context).hasFailed());
  }

  // Without a Bean Validation provider @NotBlank is not enforced: the SDK refuses the key.
  @Test
  void blankKeyFailsWithoutWarningEvenWithoutAValidator() {
    runner
        .withClassLoader(new FilteredClassLoader("jakarta.validation", "org.hibernate.validator"))
        .withPropertyValues("poli-page.api-key=")
        .run(
            context -> {
              assertThat(context).hasFailed();
              assertThat(warnings()).isEmpty();
              assertThat(eventsAboveWarn()).isEmpty();
            });
  }

  static Stream<String> wellFormedKeys() {
    return Stream.of(
        SANDBOX_KEY,
        "pp_live_" + SECRET,
        "pp_eu-prod_" + SECRET,
        "pp_" + ENV_20 + "_" + SECRET,
        "pp_a_" + SECRET,
        "pp_a1-b2-c3_" + SECRET);
  }

  @ParameterizedTest
  @MethodSource("wellFormedKeys")
  void wellFormedKeyStartsWithoutWarning(String key, CapturedOutput output) {
    startWithKey(key);

    assertThat(warnings()).isEmpty();
    assertThat(eventsAboveWarn()).isEmpty();
    // A bare env under 3 characters ("a") would match unrelated output; its pp_a_ prefix is still
    // checked.
    assertNeverShown(
        keyParts(key).stream().filter(part -> part.length() >= MIN_CHECKED_ENV_LENGTH).toList(),
        output);
  }

  static Stream<String> malformedKeys() {
    return Stream.of(
        // A valid environment name with a bad secret: still no part of the key is shown.
        "pp_sandbox_x",
        "pp_eu-prod_x",
        // A mis-pasted secret fragment can look like a valid environment name.
        "pp_abc123_" + SECRET.substring(0, 16),
        "pp_Sandbox_" + SECRET,
        "pp_2fa_" + SECRET,
        "pp_a--b_" + SECRET,
        "pp_eu-_" + SECRET,
        "pp_-eu_" + SECRET,
        "pp_eu_prod_" + SECRET,
        // The environment name's 20/21 boundary, from both sides.
        "pp_" + ENV_20 + "_" + SECRET.toUpperCase(Locale.ROOT),
        "pp_" + ENV_21 + "_" + SECRET,
        "pp_sandbox_" + SECRET.toUpperCase(Locale.ROOT),
        "pp_sandbox_" + SECRET.substring(1) + "g",
        "pp_sandbox_" + SECRET.substring(1),
        SANDBOX_KEY + "0",
        SANDBOX_KEY + "x",
        SANDBOX_KEY + "\n",
        "x" + SANDBOX_KEY,
        " " + SANDBOX_KEY,
        "pp__" + SECRET,
        "pp_" + SECRET,
        SECRET,
        "sk_live_token");
  }

  @ParameterizedTest
  @MethodSource("malformedKeys")
  void malformedKeyStartsWithOneWarningThatShowsNoPartOfTheKey(String key, CapturedOutput output) {
    startWithKey(key);

    assertThat(warnings()).containsExactly(NOT_A_KEY_WARNING);
    assertThat(eventsAboveWarn()).isEmpty();
    assertNeverShown(keyParts(key), output);
  }

  @Test
  void emptyKeyFailsStartupWithoutWarning() {
    runner
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
        .withInitializer(
            ctx ->
                ctx.getEnvironment()
                    .getPropertySources()
                    .addFirst(new MapPropertySource("key", Map.of("poli-page.api-key", ""))))
        .run(
            context -> {
              assertThat(context).hasFailed();
              assertThat(warnings()).isEmpty();
              assertThat(eventsAboveWarn()).isEmpty();
            });
  }

  @Test
  void registersDocumentModule() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY)
        .run(context -> assertThat(context).hasSingleBean(PoliPageDocumentModule.class));
  }

  @Test
  void registersEventBridgeByDefault() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY)
        .run(
            context -> {
              assertThat(context).hasSingleBean(PoliPageEventBridge.class);
            });
  }

  @Test
  void omitsEventBridgeWhenEventsDisabled() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY, "poli-page.events.enabled=false")
        .run(
            context -> {
              assertThat(context).doesNotHaveBean(PoliPageEventBridge.class);
              // Client still wires correctly without the bridge.
              assertThat(context).hasSingleBean(PoliPageClient.class);
            });
  }

  @Test
  void registersHealthIndicatorByDefault() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY)
        .run(context -> assertThat(context).hasSingleBean(PoliPageHealthIndicator.class));
  }

  @Test
  void omitsHealthIndicatorWhenDisabled() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY, "poli-page.health.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(PoliPageHealthIndicator.class));
  }

  @Test
  void registersMetricsByDefault() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY)
        .run(context -> assertThat(context).hasSingleBean(PoliPageMetrics.class));
  }

  @Test
  void omitsMetricsWhenDisabled() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY, "poli-page.metrics.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(PoliPageMetrics.class));
  }

  @Test
  void explicitPropertiesReachTheBuilder() {
    runner
        .withPropertyValues(
            "poli-page.api-key=" + SANDBOX_KEY,
            "poli-page.base-url=https://api.example.com",
            "poli-page.request-timeout=15s",
            "poli-page.retries.max-retries=4",
            "poli-page.retries.delay=750ms")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context).hasSingleBean(PoliPageClient.class);
              assertThat(clientMaxRetries(context.getBean(PoliPageClient.class))).isEqualTo(4);
            });
  }

  @Test
  void deprecatedMaxAttemptsReachesTheBuilderAsMaxRetries() {
    runner
        .withPropertyValues("poli-page.api-key=" + SANDBOX_KEY, "poli-page.retries.max-attempts=3")
        .run(
            context ->
                assertThat(clientMaxRetries(context.getBean(PoliPageClient.class))).isEqualTo(3));
  }

  /** The SDK keeps its resolved options in a package-private record: read them reflectively. */
  private static int clientMaxRetries(PoliPageClient client) throws ReflectiveOperationException {
    java.lang.reflect.Field field = PoliPageClient.class.getDeclaredField("options");
    field.setAccessible(true);
    Object options = field.get(client);
    java.lang.reflect.Method accessor = options.getClass().getDeclaredMethod("maxRetries");
    accessor.setAccessible(true);
    return (int) accessor.invoke(options);
  }

  @Configuration(proxyBeanMethods = false)
  static class UserClientConfig {
    static final PoliPageClient STUB = PoliPageClient.builder().apiKey(SANDBOX_KEY).build();

    @Bean
    PoliPageClient userPoliPageClient() {
      return STUB;
    }
  }

  private void startWithKey(String key) {
    // Validation on, as in an application: only a missing or blank key fails startup.
    runner
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
        // A property source rather than withPropertyValues, which trims the value.
        .withInitializer(
            ctx ->
                ctx.getEnvironment()
                    .getPropertySources()
                    .addFirst(new MapPropertySource("key", Map.of("poli-page.api-key", key))))
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context).hasSingleBean(PoliPageClient.class);
            });
  }

  private List<String> warnings() {
    return logs.list.stream()
        .filter(event -> event.getLevel() == Level.WARN)
        .map(ILoggingEvent::getFormattedMessage)
        .toList();
  }

  private List<ILoggingEvent> eventsAboveWarn() {
    return logs.list.stream()
        .filter(event -> event.getLevel().isGreaterOrEqual(Level.ERROR))
        .toList();
  }

  // The key, its secret, its pp_{env}_ prefix and its bare {env} segment.
  private static List<String> keyParts(String key) {
    List<String> parts = new ArrayList<>(List.of(key.strip(), SECRET));
    Matcher prefix = ENV_PREFIX.matcher(key);
    if (prefix.find()) {
      parts.add(prefix.group());
      if (!prefix.group(1).isEmpty()) {
        parts.add(prefix.group(1));
      }
    }
    return parts;
  }

  private void assertNeverShown(List<String> parts, CapturedOutput output) {
    for (String part : parts) {
      assertThat(output.getAll()).doesNotContain(part);
      assertThat(logs.list)
          .flatMap(PoliPageAutoConfigurationTest::eventText)
          .noneMatch(text -> text.contains(part));
    }
  }

  // What a layout or a structured encoder can print: the message, key/value pairs, MDC and
  // arguments.
  private static List<String> eventText(ILoggingEvent event) {
    List<String> text = new ArrayList<>();
    text.add(event.getFormattedMessage());
    if (event.getKeyValuePairs() != null) {
      event.getKeyValuePairs().forEach(pair -> text.add(pair.key + "=" + pair.value));
    }
    event.getMDCPropertyMap().forEach((name, value) -> text.add(name + "=" + value));
    if (event.getArgumentArray() != null) {
      Stream.of(event.getArgumentArray()).forEach(argument -> text.add(String.valueOf(argument)));
    }
    return text;
  }
}
