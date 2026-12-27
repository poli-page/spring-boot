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
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

/**
 * The demo: its page and manifest, the code the manifest shows, the routes' query parameters (what
 * reaches the SDK) and the answers to bad values.
 */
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

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping handlerMapping;

  @BeforeEach
  void resetApi() {
    api.resetAll();
  }

  private static final String SOURCES = "src/main/java/page/poli/example/mvc/";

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

  private static String resource(String name) throws Exception {
    try (InputStream in = DemoTest.class.getResourceAsStream("/static/" + name)) {
      assertThat(in).as(name).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static String normalized(String text) {
    return text.trim().replaceAll("\\s+", " ");
  }

  static List<String> manifestCallIds() throws Exception {
    return JsonPath.read(resource("demo-manifest.json"), "$.calls[*].id");
  }

  @Test
  void rootAnswersTheKitPage() throws Exception {
    ResponseEntity<String> response = rest.getForEntity("/", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getContentType().toString()).startsWith("text/html");
    assertThat(response.getBody()).isEqualTo(resource("poli-demo/index.html"));
  }

  @Test
  void manifestIsServedAtItsPath() throws Exception {
    ResponseEntity<String> response = rest.getForEntity("/demo-manifest.json", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getContentType().toString()).startsWith("application/json");
    assertThat(response.getBody()).isEqualTo(resource("demo-manifest.json"));
    assertThat((String) JsonPath.read(response.getBody(), "$.framework"))
        .isEqualTo("Spring Boot (MVC)");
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

  private static final Pattern NEXT_MAPPING = Pattern.compile("@\\w*Mapping\\b");

  private static String manifestField(String id, String field) throws Exception {
    List<String> values =
        JsonPath.read(resource("demo-manifest.json"), "$.calls[?(@.id=='" + id + "')]." + field);
    return values.get(0);
  }

  /**
   * The handler the app itself picks for the call's method and route, so a manifest row cannot
   * point the page at a route that does not exist or answers another verb.
   */
  private HandlerMethod handlerOf(String id) throws Exception {
    MockHttpServletRequest request =
        new MockHttpServletRequest(
            manifestField(id, "method"), manifestField(id, "route").replace("{id}", "doc_1"));
    ServletRequestPathUtils.parseAndCache(request);
    HandlerExecutionChain chain = handlerMapping.getHandler(request);
    assertThat(chain).as("handler of " + id).isNotNull();
    return (HandlerMethod) chain.getHandler();
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("manifestCallIds")
  void manifestCallIsServedByTheHandlerWhoseCodeItShows(String id) throws Exception {
    HandlerMethod handler = handlerOf(id);
    String source =
        Files.readString(Path.of(SOURCES + CONTROLLERS.get(id.substring(0, id.indexOf('-')))));
    String signature = " " + handler.getMethod().getName() + "(";
    int start = source.indexOf(signature);
    assertThat(start).as("declaration of " + handler.getMethod().getName()).isNotNegative();
    Matcher next = NEXT_MAPPING.matcher(source);
    int end = next.find(start) ? next.start() : source.length();
    String code = manifestField(id, "code");

    assertThat(handler.getBeanType().getSimpleName())
        .isEqualTo(CONTROLLERS.get(id.substring(0, id.indexOf('-'))).replace(".java", ""));
    assertThat(normalized(code)).isNotEmpty();
    assertThat(normalized(source.substring(start, end))).contains(normalized(code));
  }

  @Test
  void manifestVersionIsThePinnedPackageVersion() throws Exception {
    Path root = Path.of("").toAbsolutePath();
    while (!Files.exists(root.resolve("settings.gradle.kts"))) {
      root = root.getParent();
    }
    Properties pinned = new Properties();
    try (var in = Files.newInputStream(root.resolve("gradle.properties"))) {
      pinned.load(in);
    }

    String manifest = resource("demo-manifest.json");
    assertThat((String) JsonPath.read(manifest, "$.version"))
        .isEqualTo(pinned.getProperty("version"));
    assertThat((String) JsonPath.read(manifest, "$.package"))
        .isEqualTo("poli-page-spring-boot-starter");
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

  /** The page keys the stored document on {@code id}, so the store route answers one. */
  @Test
  void storeAnswersTheDocumentIdAsIdAndKeepsTheDescriptor() throws Exception {
    stubRender();

    ResponseEntity<String> response = rest.postForEntity("/documents", null, String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    JSONAssert.assertEquals(
        "{\"id\": \"doc_1\", \"documentId\": \"doc_1\"}", response.getBody(), false);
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
