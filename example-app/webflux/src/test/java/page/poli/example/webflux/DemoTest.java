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
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.result.method.annotation.RequestMappingHandlerMapping;

/**
 * The demo: its page and manifest, the code the manifest shows, and the routes' query parameters
 * against a stubbed API: what each route sends the SDK, and so the API, with and without them.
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

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping mappings;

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

  private static final String SOURCES = "src/main/java/page/poli/example/webflux/";

  /** One call per route, in the order the page lists them; the id's prefix names its controller. */
  private static final List<String> CALL_IDS =
      List.of(
          "render-pdf",
          "render-stream",
          "render-file",
          "render-preview",
          "documents-store",
          "documents-get",
          "documents-preview",
          "documents-thumbnails",
          "documents-proof",
          "documents-verify",
          "documents-delete",
          "auth-whoami",
          "errors-not-found");

  private static final Map<String, String> CONTROLLERS =
      Map.of(
          "render", "RenderController.java",
          "documents", "DocumentController.java",
          "auth", "IdentityController.java",
          "errors", "ErrorController.java");

  private static String resource(String name) throws IOException {
    try (InputStream in = DemoTest.class.getResourceAsStream("/static/" + name)) {
      assertThat(in).as(name).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static String normalized(String text) {
    return text.trim().replaceAll("\\s+", " ");
  }

  static List<String> manifestCallIds() throws IOException {
    return JsonPath.read(resource("demo-manifest.json"), "$.calls[*].id");
  }

  @Test
  void rootAnswersTheKitPage() throws Exception {
    web.get()
        .uri("/")
        .exchange()
        .expectStatus()
        .isOk()
        .expectHeader()
        .contentTypeCompatibleWith("text/html")
        .expectBody(String.class)
        .isEqualTo(resource("poli-demo/index.html"));
  }

  @Test
  void manifestIsServedAtItsPath() throws Exception {
    web.get()
        .uri("/demo-manifest.json")
        .exchange()
        .expectStatus()
        .isOk()
        .expectHeader()
        .contentTypeCompatibleWith("application/json")
        .expectBody(String.class)
        .isEqualTo(resource("demo-manifest.json"));
    assertThat((String) JsonPath.read(resource("demo-manifest.json"), "$.framework"))
        .isEqualTo("Spring Boot (WebFlux)");
  }

  @Test
  void manifestListsACallPerRoute() throws Exception {
    assertThat(manifestCallIds()).containsExactlyElementsOf(CALL_IDS);
  }

  /** The kit leaves out, without an error, a call whose group it does not list. */
  @Test
  void theKitShowsEveryGroupOfTheManifest() throws Exception {
    List<String> groups = JsonPath.read(resource("demo-manifest.json"), "$.calls[*].group");
    String shown =
        resource("poli-demo/demo.js")
            .lines()
            .filter(line -> line.startsWith("const GROUPS = "))
            .findFirst()
            .orElseThrow();

    assertThat(groups).allSatisfy(group -> assertThat(shown).contains("'" + group + "'"));
  }

  /** The page fetches {@code method route}, so each pair must be a mapping of the app. */
  @Test
  void manifestMethodsAndRoutesAreMappedByTheApp() throws Exception {
    Set<String> mapped = new HashSet<>();
    mappings
        .getHandlerMethods()
        .keySet()
        .forEach(
            info ->
                info.getMethodsCondition()
                    .getMethods()
                    .forEach(
                        method ->
                            info.getPatternsCondition()
                                .getPatterns()
                                .forEach(
                                    pattern ->
                                        mapped.add(method + " " + pattern.getPatternString()))));
    List<String> methods = JsonPath.read(resource("demo-manifest.json"), "$.calls[*].method");
    List<String> routes = JsonPath.read(resource("demo-manifest.json"), "$.calls[*].route");

    assertThat(methods).hasSameSizeAs(routes);
    for (int i = 0; i < methods.size(); i++) {
      assertThat(mapped).contains(methods.get(i) + " " + routes.get(i));
    }
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("manifestCallIds")
  void manifestCodeIsInItsHandlerVerbatim(String id) throws Exception {
    List<String> codes =
        JsonPath.read(resource("demo-manifest.json"), "$.calls[?(@.id=='" + id + "')].code");
    String code = codes.get(0);
    String handler =
        Files.readString(Path.of(SOURCES + CONTROLLERS.get(id.substring(0, id.indexOf('-')))));

    assertThat(normalized(code)).isNotEmpty();
    assertThat(normalized(handler)).contains(normalized(code));
  }

  @Test
  void manifestVersionIsThePinnedPackageVersion() throws Exception {
    Path root = Path.of("").toAbsolutePath();
    while (!Files.exists(root.resolve("settings.gradle.kts"))) {
      root = root.getParent();
    }
    Properties pinned = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve("gradle.properties"))) {
      pinned.load(in);
    }

    String manifest = resource("demo-manifest.json");
    assertThat((String) JsonPath.read(manifest, "$.version"))
        .isEqualTo(pinned.getProperty("version"));
    assertThat((String) JsonPath.read(manifest, "$.package"))
        .isEqualTo("poli-page-spring-boot-starter-webflux");
  }

  @Test
  void everyKitFileMatchesItsStamp() throws Exception {
    Map<String, String> files = JsonPath.read(resource("poli-demo/STAMP.json"), "$.files");

    assertThat(files).isNotEmpty();
    for (Map.Entry<String, String> file : files.entrySet()) {
      try (InputStream in =
          DemoTest.class.getResourceAsStream("/static/poli-demo/" + file.getKey())) {
        assertThat(in).as(file.getKey()).isNotNull();
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(in.readAllBytes());
        assertThat(HexFormat.of().formatHex(digest)).as(file.getKey()).isEqualTo(file.getValue());
      }
    }
  }

  /** The page keys the stored document on {@code id}, so the store route answers one. */
  @Test
  void storeAnswersTheDocumentIdAsIdAndKeepsTheDescriptor() {
    web.post()
        .uri("/documents")
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.id")
        .isEqualTo("doc_1")
        .jsonPath("$.documentId")
        .isEqualTo("doc_1")
        .jsonPath("$.pageCount")
        .isEqualTo(1);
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

  @ParameterizedTest(name = "{0} sends {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          ''                      | {}
          ?width=&format=         | {}
          ?width=64               | {"thumbnails": {"width": 64}}
          ?width=1200&format=webp | {"thumbnails": {"width": 1200, "format": "webp"}}
          ?format=jpeg            | {"thumbnails": {"format": "jpeg"}}
          """)
  void thumbnailsSendTheSdkOnlyTheOptionsTheQueryGives(String query, String sent) {
    web.get().uri("/documents/doc_1/thumbnails" + query).exchange().expectStatus().isOk();

    api.verify(
        postRequestedFor(urlPathEqualTo("/v1/documents/doc_1/thumbnails"))
            .withRequestBody(equalToJson(sent)));
  }

  @ParameterizedTest(name = "{0} answers 400: {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          width=63   | width must be an integer from 64 to 1200
          width=1201 | width must be an integer from 64 to 1200
          width=0    | width must be an integer from 64 to 1200
          width=wide | width must be an integer
          format=gif | format must be png, jpeg or webp
          format=PNG | format must be png, jpeg or webp
          """)
  void thumbnailsInvalidValuesAnswer400WithAJsonBody(String query, String message)
      throws Exception {
    String body =
        web.get()
            .uri("/documents/doc_1/thumbnails?" + query)
            .exchange()
            .expectStatus()
            .isBadRequest()
            .expectHeader()
            .contentTypeCompatibleWith("application/json")
            .expectBody(String.class)
            .returnResult()
            .getResponseBody();

    JSONAssert.assertEquals(
        """
        {"code": "VALIDATION_ERROR", "message": "%s", "status": 400, "requestId": null}
        """
            .formatted(message),
        body,
        true);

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
