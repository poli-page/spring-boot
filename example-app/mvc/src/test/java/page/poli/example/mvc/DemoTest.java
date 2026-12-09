package page.poli.example.mvc;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static page.poli.sdk.spring.TestKeys.SANDBOX_KEY;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The demo routes' query parameters: what reaches the SDK, and the answers to bad values. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoTest {

  private static final WireMockServer api = new WireMockServer(options().dynamicPort());

  @DynamicPropertySource
  static void poliPage(DynamicPropertyRegistry registry) {
    api.start();
    registry.add("poli-page.api-key", () -> SANDBOX_KEY);
    registry.add("poli-page.base-url", api::baseUrl);
  }

  @AfterAll
  static void stopApi() {
    api.stop();
  }

  @Autowired TestRestTemplate rest;

  @BeforeEach
  void resetApi() {
    api.resetAll();
  }

  /** The render call answers a descriptor whose presigned URL serves the PDF. */
  private static void stubRender() {
    api.stubFor(
        post(urlPathEqualTo("/v1/render"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"documentId\": \"doc_1\", \"presignedPdfUrl\": \"%s/files/welcome.pdf\"}"
                            .formatted(api.baseUrl()))));
    api.stubFor(
        get(urlPathEqualTo("/files/welcome.pdf"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/pdf")
                    .withBody("%PDF-1.7")));
  }

  private static String renderBody(String project, String template, String name) {
    return "{\"project\": \"%s\", \"template\": \"%s\", \"data\": {\"name\": \"%s\"}}"
        .formatted(project, template, name);
  }

  @ParameterizedTest(name = "{0} {1} sends {2}/{3}/{4}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          /render/pdf    |                                             | getting-started | welcome | SDK Demo
          /render/pdf    | ?name=Ada                                   | getting-started | welcome | Ada
          /render/pdf    | ?project=other&template=invoice&name=Grace  | other           | invoice | Grace
          /render/stream |                                             | getting-started | welcome | SDK Demo
          /render/stream | ?name=Ada                                   | getting-started | welcome | Ada
          """)
  void renderRoutesSendTheQueryToTheSdk(
      String path, String query, String project, String template, String name) {
    stubRender();

    ResponseEntity<byte[]> response =
        rest.getForEntity(path + (query == null ? "" : query), byte[].class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    api.verify(
        1,
        postRequestedFor(urlPathEqualTo("/v1/render"))
            .withRequestBody(equalToJson(renderBody(project, template, name), false, true)));
  }

  @ParameterizedTest(name = "POST {0} sends {1}/{2}/{3}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          /documents    | getting-started | welcome | SDK Demo
          /documents?project=other&template=invoice&name=Grace | other | invoice | Grace
          /render/file  | getting-started | welcome | SDK Demo
          /render/file?project=other&template=invoice&name=Grace | other | invoice | Grace
          """)
  void postRoutesSendTheQueryToTheSdk(String path, String project, String template, String name)
      throws Exception {
    stubRender();

    ResponseEntity<String> response = rest.postForEntity(path, null, String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    api.verify(
        1,
        postRequestedFor(urlPathEqualTo("/v1/render"))
            .withRequestBody(equalToJson(renderBody(project, template, name), false, true)));
    if (path.startsWith("/render/file")) {
      String reported = JsonPath.read(response.getBody(), "$.path");
      Path written = Path.of(reported);
      try {
        assertThat(written).endsWith(Path.of("example-app", "output", "welcome.pdf"));
        assertThat(written).hasContent("%PDF-1.7");
      } finally {
        Files.deleteIfExists(written);
        Files.deleteIfExists(written.getParent());
      }
    }
  }

  @Test
  void unknownTemplateAnswersTheTemplateNotFoundPayload() throws Exception {
    api.stubFor(
        post(urlPathEqualTo("/v1/render"))
            .withRequestBody(
                equalToJson(
                    renderBody("getting-started", "does-not-exist", "SDK Demo"), false, true))
            .willReturn(
                aResponse()
                    .withStatus(404)
                    .withHeader("Content-Type", "application/json")
                    .withHeader("x-request-id", "req_not_found")
                    .withBody(
                        """
                        {"error": "TEMPLATE_NOT_FOUND",
                         "detail": "Template does-not-exist not found"}
                        """)));

    ResponseEntity<String> response =
        rest.getForEntity("/render/pdf?template=does-not-exist", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    JSONAssert.assertEquals(
        """
        {"code": "TEMPLATE_NOT_FOUND", "status": 404,
         "message": "Template does-not-exist not found", "requestId": "req_not_found"}
        """,
        response.getBody(),
        true);
  }

  private static void stubThumbnails() {
    api.stubFor(
        post(urlPathEqualTo("/v1/documents/doc_1/thumbnails"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"thumbnails\": []}")));
  }

  @ParameterizedTest(name = "{0} sends width {1} and format {2}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          /documents/doc_1/thumbnails                       | 240  | png
          /documents/doc_1/thumbnails?width=64              | 64   | png
          /documents/doc_1/thumbnails?width=1200&format=webp | 1200 | webp
          /documents/doc_1/thumbnails?format=jpeg           | 240  | jpeg
          """)
  void thumbnailsPassWidthAndFormatToTheSdk(String path, int width, String format) {
    stubThumbnails();

    ResponseEntity<String> response = rest.getForEntity(path, String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    api.verify(
        1,
        postRequestedFor(urlPathEqualTo("/v1/documents/doc_1/thumbnails"))
            .withRequestBody(matchingJsonPath("$.thumbnails.width", equalTo(String.valueOf(width))))
            .withRequestBody(matchingJsonPath("$.thumbnails.format", equalTo(format))));
  }

  @ParameterizedTest(name = "{0} answers 400 naming {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          width=63      | width
          width=1201    | width
          width=wide    | width
          format=gif    | format
          format=PNG    | format
          """)
  void thumbnailsRejectOutOfRangeValues(String query, String parameter) throws Exception {
    ResponseEntity<String> response =
        rest.getForEntity("/documents/doc_1/thumbnails?" + query, String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getHeaders().getContentType().toString()).startsWith("application/json");
    JSONAssert.assertEquals(
        "{\"status\": 400, \"parameter\": \"%s\"}".formatted(parameter), response.getBody(), false);
    assertThat(api.getAllServeEvents()).isEmpty();
  }

  @Test
  void renderToFileWritesUnderTheProjectRootWhateverTheWorkingDirectory(@TempDir Path root)
      throws Exception {
    Files.createFile(root.resolve("settings.gradle.kts"));
    Path module = Files.createDirectories(root.resolve("example-app").resolve("mvc"));

    assertThat(RenderController.outputPath(module))
        .isEqualTo(root.resolve("example-app").resolve("output").resolve("welcome.pdf"));
  }

  @Test
  void outputPathFallsBackToTheWorkingDirectoryWithoutAProjectRoot(@TempDir Path directory) {
    assertThat(RenderController.outputPath(directory))
        .isEqualTo(directory.resolve("example-app").resolve("output").resolve("welcome.pdf"));
  }
}
