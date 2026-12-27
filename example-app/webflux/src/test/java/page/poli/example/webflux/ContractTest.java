package page.poli.example.webflux;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import page.poli.sdk.spring.contract.ContractMockServer;
import page.poli.sdk.spring.contract.ContractSuite;

/**
 * The API contract's {@code impl} cases against this example app: its SDK points at a local server
 * that answers each case's responses, through the starter's {@code poli-page.base-url}, and the
 * app's answer and the SDK's requests are compared with the case. Run with {@code
 * POLI_CONTRACT=<path to contract.json>}: every case must pass, and the test fails without it. The
 * app's demo manifest is held to the same contract's demo routes.
 */
@SpringBootTest
@AutoConfigureWebTestClient
class ContractTest {

  private static final ContractMockServer api = ContractMockServer.start();

  @DynamicPropertySource
  static void poliPage(DynamicPropertyRegistry registry) {
    registry.add("poli-page.api-key", () -> ContractSuite.API_KEY);
    registry.add("poli-page.base-url", api::origin);
  }

  @AfterAll
  static void stopApi() {
    api.close();
  }

  @Autowired WebTestClient web;

  @Test
  void demoManifestMakesTheContractsDemoCalls() throws Exception {
    ContractSuite.checkDemoManifest(Path.of("src/main/resources/static/demo-manifest.json"));
  }

  @TestFactory
  List<DynamicTest> implCases() {
    // The cases that fail every attempt wait out the SDK's default retry delays.
    WebTestClient client = web.mutate().responseTimeout(Duration.ofSeconds(60)).build();
    return ContractSuite.tests(
        api,
        (method, path) -> {
          EntityExchangeResult<byte[]> result =
              client
                  .method(HttpMethod.valueOf(method))
                  .uri(path)
                  .exchange()
                  .expectBody(byte[].class)
                  .returnResult();
          HttpHeaders headers = result.getResponseHeaders();
          byte[] body = result.getResponseBody();
          return new ContractSuite.AppAnswer(
              result.getStatus().value(),
              headers.getFirst(HttpHeaders.LOCATION),
              headers.getFirst(HttpHeaders.CONTENT_TYPE),
              body == null ? new byte[0] : body);
        });
  }
}
