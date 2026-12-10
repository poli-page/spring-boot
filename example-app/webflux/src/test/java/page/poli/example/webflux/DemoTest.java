package page.poli.example.webflux;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static page.poli.sdk.spring.TestKeys.SANDBOX_KEY;

import com.github.tomakehurst.wiremock.WireMockServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * The demo routes' query parameters, against a stubbed API: what each route sends the SDK, and so
 * the API, with and without them.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoTest {

  private static final WireMockServer api = new WireMockServer(options().dynamicPort());

  private static final Path OUTPUT = outputDir().resolve("welcome.pdf");

  private static final String DESCRIPTOR =
      """
      {"documentId": "doc_1", "organizationId": "org_1", "environment": "sandbox",
       "format": "A4", "pageCount": 1, "sizeBytes": 3, "createdAt": "2026-01-01T00:00:00Z",
       "metadata": {}, "presignedPdfUrl": "%s/files/doc_1.pdf",
       "expiresAt": "2026-01-01T01:00:00Z"}
      """;

  @DynamicPropertySource
  static void poliPage(DynamicPropertyRegistry registry) {
    api.start();
    registry.add("poli-page.api-key", () -> SANDBOX_KEY);
    registry.add("poli-page.base-url", api::baseUrl);
    registry.add("example.output-file", OUTPUT::toString);
  }

  private static Path outputDir() {
    try {
      return Files.createTempDirectory("demo-output");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @AfterAll
  static void stopApi() {
    api.stop();
  }

  @Autowired WebTestClient web;

  @BeforeEach
  void stubApi() {
    api.resetAll();
    api.stubFor(
        post(urlPathEqualTo("/v1/render"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(DESCRIPTOR.formatted(api.baseUrl()))));
    api.stubFor(
        get(urlPathEqualTo("/files/doc_1.pdf"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/pdf")
                    .withBody("pdf")));
    api.stubFor(
        post(urlPathEqualTo("/v1/documents/doc_1/thumbnails"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"thumbnails\": []}")));
  }

  @ParameterizedTest(name = "{0} {1}")
  @CsvSource(
      delimiter = '|',
      value = {
        "GET|/render/pdf",
        "GET|/render/stream",
        "POST|/render/file",
        "POST|/documents",
      })
  void noParameterKeepsTheDefaultInput(String method, String path) {
    call(method, path).expectStatus().isOk();

    api.verify(
        postRequestedFor(urlPathEqualTo("/v1/render"))
            .withRequestBody(
                equalToJson(
                    """
                    {"project": "getting-started", "template": "welcome",
                     "data": {"name": "SDK Demo"}}
                    """)));
  }

  @ParameterizedTest(name = "{0} {1}")
  @CsvSource(
      delimiter = '|',
      value = {
        "GET|/render/pdf",
        "GET|/render/stream",
        "POST|/render/file",
        "POST|/documents",
      })
  void queryParametersReachTheSdkInput(String method, String path) {
    call(method, path + "?project=other&template=invoice&name=Ada").expectStatus().isOk();

    api.verify(
        postRequestedFor(urlPathEqualTo("/v1/render"))
            .withRequestBody(
                equalToJson(
                    """
                    {"project": "other", "template": "invoice", "data": {"name": "Ada"}}
                    """)));
  }

  @Test
  void renderFileWritesToTheConfiguredOutputFile() throws Exception {
    web.post()
        .uri("/render/file")
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.path")
        .isEqualTo(OUTPUT.toAbsolutePath().toString())
        .jsonPath("$.sizeBytes")
        .isEqualTo(3);

    assertThat(Files.readString(OUTPUT)).isEqualTo("pdf");
  }

  @Test
  void nameAloneKeepsTheDefaultProjectAndTemplate() {
    call("GET", "/render/pdf?name=Ada").expectStatus().isOk();

    api.verify(
        postRequestedFor(urlPathEqualTo("/v1/render"))
            .withRequestBody(
                equalToJson(
                    """
                    {"project": "getting-started", "template": "welcome",
                     "data": {"name": "Ada"}}
                    """)));
  }

  @Test
  void unknownTemplateAnswersTheTemplateNotFoundPayload() {
    api.stubFor(
        post(urlPathEqualTo("/v1/render"))
            .withRequestBody(equalToJson("{\"template\": \"does-not-exist\"}", true, true))
            .atPriority(1)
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

    web.get()
        .uri("/render/pdf?template=does-not-exist")
        .exchange()
        .expectStatus()
        .isNotFound()
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("TEMPLATE_NOT_FOUND")
        .jsonPath("$.status")
        .isEqualTo(404)
        .jsonPath("$.requestId")
        .isEqualTo("req_not_found");
  }

  @Test
  void thumbnailsDefaultToTheSameSizeAndFormatAsBefore() {
    web.get().uri("/documents/doc_1/thumbnails").exchange().expectStatus().isOk();

    api.verify(
        postRequestedFor(urlPathEqualTo("/v1/documents/doc_1/thumbnails"))
            .withRequestBody(
                equalToJson("{\"thumbnails\": {\"width\": 240, \"format\": \"png\"}}")));
  }

  @ParameterizedTest(name = "width={0} format={1}")
  @CsvSource({"64,png", "600,jpeg", "1200,webp"})
  void thumbnailsPassWidthAndFormatToTheSdk(int width, String format) {
    web.get()
        .uri("/documents/doc_1/thumbnails?width={w}&format={f}", width, format)
        .exchange()
        .expectStatus()
        .isOk();

    api.verify(
        postRequestedFor(urlPathEqualTo("/v1/documents/doc_1/thumbnails"))
            .withRequestBody(
                equalToJson(
                    "{\"thumbnails\": {\"width\": %d, \"format\": \"%s\"}}"
                        .formatted(width, format))));
  }

  @ParameterizedTest(name = "width={0} format={1}")
  @CsvSource({"63,png", "1201,png", "0,png", "wide,png", "240,gif", "240,PNG"})
  void thumbnailsOutOfRangeValuesAnswer400WithAJsonBody(String width, String format) {
    web.get()
        .uri("/documents/doc_1/thumbnails?width={w}&format={f}", width, format)
        .exchange()
        .expectStatus()
        .isBadRequest()
        .expectHeader()
        .contentTypeCompatibleWith("application/json")
        .expectBody()
        .jsonPath("$.code")
        .isEqualTo("INVALID_PARAMETER")
        .jsonPath("$.status")
        .isEqualTo(400)
        .jsonPath("$.message")
        .isNotEmpty();

    api.verify(0, postRequestedFor(urlPathEqualTo("/v1/documents/doc_1/thumbnails")));
  }

  @Test
  void renderFileWritesUnderTheProjectRootWhateverTheWorkingDirectory(@TempDir Path root)
      throws Exception {
    Files.createFile(root.resolve("settings.gradle.kts"));
    Path module = Files.createDirectories(root.resolve("example-app").resolve("webflux"));
    Path expected = root.resolve("example-app").resolve("output").resolve("welcome.pdf");

    assertThat(RenderController.outputPath(module)).isEqualTo(expected);
    assertThat(RenderController.outputPath(root)).isEqualTo(expected);
  }

  @Test
  void renderFileFallsBackToTheWorkingDirectoryOutsideAGradleBuild(@TempDir Path dir) {
    assertThat(RenderController.outputPath(dir))
        .isEqualTo(dir.resolve("example-app").resolve("output").resolve("welcome.pdf"));
  }

  private WebTestClient.ResponseSpec call(String method, String uri) {
    return "POST".equals(method) ? web.post().uri(uri).exchange() : web.get().uri(uri).exchange();
  }
}
