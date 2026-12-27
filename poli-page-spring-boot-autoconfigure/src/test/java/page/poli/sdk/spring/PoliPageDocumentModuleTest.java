package page.poli.sdk.spring;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
}
