package page.poli.sdk.spring.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** The contract runner's own rules, on small contracts. */
class ContractSuiteTest {

  private static final ContractMockServer server = ContractMockServer.start();
  private static final HttpClient http = HttpClient.newHttpClient();

  @TempDir Path dir;

  @AfterAll
  static void stopServer() {
    server.close();
  }

  /** An app that POSTs {@code {"a": 1}} to the server and answers what the server answered. */
  private static ContractSuite.AppAnswer forward(String method, String path) throws Exception {
    HttpResponse<byte[]> response =
        http.send(
            HttpRequest.newBuilder(URI.create(server.origin() + "/v1/echo"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"a\": 1}"))
                .build(),
            HttpResponse.BodyHandlers.ofByteArray());
    return new ContractSuite.AppAnswer(
        response.statusCode(),
        null,
        response.headers().firstValue("content-type").orElse(null),
        response.body());
  }

  private static String implCase(String id, String expect) {
    return """
        {"id": "%s", "kind": "impl", "request": {"method": "GET", "path": "/echo"},
         "responses": [{"status": 200, "text": "ok"}], "expect": %s}
        """
        .formatted(id, expect);
  }

  private String contract(int formatVersion, String... cases) throws IOException {
    Path file = dir.resolve("contract.json");
    Files.writeString(
        file,
        "{\"formatVersion\": %d, \"cases\": [%s]}"
            .formatted(formatVersion, Arrays.stream(cases).collect(Collectors.joining(","))));
    return file.toString();
  }

  private static List<DynamicTest> suite(String contractPath) {
    return ContractSuite.tests(contractPath, server, ContractSuiteTest::forward);
  }

  private static void run(DynamicTest test) throws Throwable {
    test.getExecutable().execute();
  }

  @ParameterizedTest(name = "{0} passes: {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          {"status": 200}                                                  | true
          {"status": 201}                                                  | false
          {"text": "ok"}                                                   | true
          {"text": "no"}                                                   | false
          {"base64": "b2s="}                                               | true
          {"base64": "bm8="}                                               | false
          {"requests": [{"method": "POST", "json": {"a": 1}}]}             | true
          {"requests": [{"method": "POST", "json": {"a": 2}}]}             | false
          {"unknown": 1}                                                   | false
          """)
  void aCaseCountsAsPassedOnlyWhenItsExpectationHolds(String expect, boolean passes)
      throws Throwable {
    List<DynamicTest> tests = suite(contract(4, implCase("impl.one", expect)));

    if (passes) {
      assertThatCode(() -> run(tests.get(0))).doesNotThrowAnyException();
      assertThatCode(() -> run(tests.get(1))).doesNotThrowAnyException();
    } else {
      assertThatThrownBy(() -> run(tests.get(0))).isInstanceOf(AssertionError.class);
      assertThatThrownBy(() -> run(tests.get(1)))
          .isInstanceOf(AssertionError.class)
          .hasMessageContaining("impl.one");
    }
  }

  @Test
  void theLastTestFailsForACaseThatDidNotRun() throws Throwable {
    String ok = "{\"status\": 200}";
    List<DynamicTest> tests =
        suite(
            contract(
                4,
                implCase("impl.one", ok),
                "{\"id\": \"sdk.one\", \"kind\": \"sdk\"}",
                implCase("impl.two", ok)));

    assertThatCode(() -> run(tests.get(0))).doesNotThrowAnyException();

    assertThat(tests)
        .extracting(DynamicTest::getDisplayName)
        .containsExactly("impl.one", "impl.two", "every impl case passed");
    assertThatThrownBy(() -> run(tests.get(2)))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("[impl.two]");
  }

  /** A demo manifest is checked on its calls only: these are the ones DEMO_CONTRACT asks for. */
  private static final List<String> DEMO_CALLS =
      List.of(
          "{\"call\": \"render().pdf()\", \"method\": \"GET\", \"route\": \"/render/pdf\"}",
          "{\"call\": \"authAsync().whoami()\", \"method\": \"GET\", \"route\": \"/me\"}",
          "{\"call\": \"renderToFile()\", \"method\": \"POST\", \"route\": \"/render/file\"}",
          "{\"call\": \"render().pdf()\", \"method\": \"GET\", \"route\": \"/errors/not-found\"}");

  private static final String DEMO_CONTRACT =
      """
      {"formatVersion": 4,
       "sdkMethods": [{"method": "render.pdf"}, {"method": "auth.whoami"}],
       "implDemo": {"render.pdf": {"method": "GET", "path": "/render/pdf"},
                    "auth.whoami": {"method": "GET", "path": "/me"}}}
      """;

  @ParameterizedTest(name = "added {0}, dropped {1}: {2}")
  @CsvSource(
      nullValues = "null",
      textBlock =
          """
          null,   null, null
          /extra, null, not in the contract: render().pdf() GET /extra
          null,   /me,  missing: auth.whoami GET /me
          """)
  void aDemoManifestMustMakeExactlyTheContractsDemoCalls(
      String added, String dropped, String problem) throws Exception {
    List<String> calls = new ArrayList<>(DEMO_CALLS);
    if (added != null) {
      calls.add(
          "{\"call\": \"render().pdf()\", \"method\": \"GET\", \"route\": \"%s\"}"
              .formatted(added));
    }
    if (dropped != null) {
      calls.removeIf(call -> call.contains("\"" + dropped + "\""));
    }
    Path contract = Files.writeString(dir.resolve("contract.json"), DEMO_CONTRACT);
    Path manifest =
        Files.writeString(
            dir.resolve("demo-manifest.json"),
            "{\"calls\": [%s]}".formatted(String.join(",", calls)));

    ThrowingCallable check = () -> ContractSuite.checkDemoManifest(contract.toString(), manifest);

    if (problem == null) {
      assertThatCode(check).doesNotThrowAnyException();
    } else {
      assertThatThrownBy(check).isInstanceOf(AssertionError.class).hasMessageContaining(problem);
    }
  }

  @ParameterizedTest(name = "pin {0}")
  @ValueSource(
      strings = {"", "main v0.29.0", "v0.29.0", "9452b339babb148b30a27131baf2db62bde8f519"})
  void theCheckScriptIsFetchedOnlyFromThePinnedCommit(String pin) {
    assertThatThrownBy(() -> ContractSuite.checkScriptUrl(pin))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("api-contract.pin");
  }

  @ParameterizedTest(name = "POLI_CONTRACT={0}")
  @CsvSource(
      nullValues = "null",
      textBlock =
          """
          null,          POLI_CONTRACT is not set
          '',            POLI_CONTRACT is not set
          /no/such.json, cannot read the contract
          """)
  void aMissingContractFails(String path, String message) {
    assertThatThrownBy(() -> suite(path))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(message);
  }

  @ParameterizedTest(name = "POLI_CONTRACT={0}")
  @NullAndEmptySource
  void theManifestCheckFailsWithoutAContract(String path) {
    assertThatThrownBy(() -> ContractSuite.checkDemoManifest(path, dir))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("POLI_CONTRACT is not set");
  }

  @ParameterizedTest(name = "format {0}, case kind {1}")
  @CsvSource(
      textBlock =
          """
          2, impl,  unsupported contract formatVersion 2
          4, other, unknown kind 'other'
          4, sdk,   has no impl case
          """)
  void anUnusableContractFails(int formatVersion, String kind, String message) throws IOException {
    String path = contract(formatVersion, "{\"id\": \"a.case\", \"kind\": \"" + kind + "\"}");

    assertThatThrownBy(() -> suite(path))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(message);
  }
}
