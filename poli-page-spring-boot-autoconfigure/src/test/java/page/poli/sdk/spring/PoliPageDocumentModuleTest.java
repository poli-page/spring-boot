package page.poli.sdk.spring;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import page.poli.sdk.model.DocumentDescriptor;

class PoliPageDocumentModuleTest {

  private final ObjectMapper json = new ObjectMapper().registerModule(new PoliPageDocumentModule());

  @ParameterizedTest(name = "{0} is written {1}")
  @CsvSource({
    "'\"2026-10-06T09:45:22.000Z\"', '\"2026-10-06T09:45:22.000Z\"'",
    "'\"2026-10-06T09:45:22Z\"', '\"2026-10-06T09:45:22.000Z\"'",
    "'\"2026-10-06T09:45:22.120Z\"', '\"2026-10-06T09:45:22.120Z\"'",
    "'\"2026-10-06T11:45:22+02:00\"', '\"2026-10-06T09:45:22.000Z\"'",
    "null, null"
  })
  void deleteAfterIsWrittenAsTheApiWritesIt(String sent, String written) throws Exception {
    DocumentDescriptor doc =
        json.readValue("{\"deleteAfter\":" + sent + "}", DocumentDescriptor.class);

    assertThat(json.valueToTree(doc).get("deleteAfter")).isEqualTo(json.readTree(written));
  }

  @ParameterizedTest
  @EnumSource(
      value = JsonInclude.Include.class,
      names = {"NON_ABSENT", "NON_EMPTY"})
  void emptyDeleteAfterIsLeftOutWhenTheApplicationExcludesIt(JsonInclude.Include inclusion)
      throws Exception {
    // Spring Boot registers Jdk8Module, which lets Jackson see an empty Optional as absent.
    ObjectMapper excluding =
        json.copy().registerModule(new Jdk8Module()).setSerializationInclusion(inclusion);
    DocumentDescriptor doc =
        excluding.readValue("{\"deleteAfter\":null}", DocumentDescriptor.class);

    assertThat(excluding.valueToTree(doc).has("deleteAfter")).isFalse();
  }
}
