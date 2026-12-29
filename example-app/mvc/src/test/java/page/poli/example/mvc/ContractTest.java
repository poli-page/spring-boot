package page.poli.example.mvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import page.poli.sdk.spring.contract.ContractMockServer;
import page.poli.sdk.spring.contract.ContractSuite;

/**
 * The API contract's {@code impl} cases against this example app: its SDK points at a local server
 * that answers each case's responses, through the starter's {@code poli-page.base-url}, and the
 * app's answer and the SDK's requests are compared with the case. Run with {@code
 * POLI_CONTRACT=<path to contract.json>}: every case must pass, and the test fails without it. The
 * app's demo manifest is held to the same contract's demo routes, and so are the repository's
 * README and docs pages (here only: the WebFlux app's run would check the same files).
 */
@SpringBootTest
@AutoConfigureMockMvc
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

  @Autowired MockMvc mvc;

  @Test
  void demoManifestMakesTheContractsDemoCalls() throws Exception {
    ContractSuite.checkDemoManifest(Path.of("src/main/resources/static/demo-manifest.json"));
  }

  @Test
  void readmeAndDocsNameTheContractsDemoRoutes() throws Exception {
    ContractSuite.checkDocs();
  }

  @Test
  void sdkPinTestsThePinnedContract() throws Exception {
    ContractSuite.checkPins();
  }

  @TestFactory
  List<DynamicTest> implCases() {
    return ContractSuite.tests(
        api,
        (method, path) -> {
          MvcResult result = mvc.perform(request(HttpMethod.valueOf(method), path)).andReturn();
          // A streamed body is written on an async dispatch.
          if (result.getRequest().isAsyncStarted()) {
            result = mvc.perform(asyncDispatch(result)).andReturn();
          }
          MockHttpServletResponse response = result.getResponse();
          return new ContractSuite.AppAnswer(
              response.getStatus(),
              response.getHeader(HttpHeaders.LOCATION),
              response.getContentType(),
              response.getContentAsByteArray());
        });
  }
}
