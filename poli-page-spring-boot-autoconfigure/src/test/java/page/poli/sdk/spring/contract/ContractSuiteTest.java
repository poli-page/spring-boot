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
import java.util.Map;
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
    List<DynamicTest> tests = suite(contract(6, implCase("impl.one", expect)));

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
                6,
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
          demoCall("render().pdf()", "GET", "/render/pdf", "Render", "\"template\""),
          demoCall("authAsync().whoami()", "GET", "/me", "Identity", ""),
          demoCall(
              "renderToFile()",
              "POST",
              "/render/file",
              "Render",
              "\"project\", \"template\", \"name\""),
          demoCall("render().pdf()", "GET", "/errors/not-found", "Errors", ""));

  private static String demoCall(
      String call, String method, String route, String group, String fields) {
    return """
        {"call": "%s", "method": "%s", "route": "%s", "group": "%s", "fields": [%s]}"""
        .formatted(call, method, route, group, fields);
  }

  private static final String DEMO_CONTRACT =
      """
      {"formatVersion": 6,
       "sdkMethods": [{"method": "render.pdf"}, {"method": "auth.whoami"}],
       "implDemo": {"render.pdf": {"method": "GET", "path": "/render/pdf",
                                   "group": "Render", "fields": ["template"]},
                    "auth.whoami": {"method": "GET", "path": "/me",
                                    "group": "Identity", "fields": []}}}
      """;

  private static final String DEMO_CONTRACT_ME =
      """
      {"formatVersion": 6, "sdkMethods": [{"method": "auth.whoami"}],
       "implDemo": {"auth.whoami": {"method": "GET", "path": "/me"}}}
      """;

  @ParameterizedTest(name = "added {0}, dropped {1}, {2} becomes {3}: {4}")
  @CsvSource(
      delimiter = '|',
      nullValues = "null",
      textBlock =
          """
          null   | null | null         | null        | null
          /extra | null | null         | null        | GET /extra
          null   | /me  | null         | null        | GET /me
          null   | null | "Identity"   | "Documents" | group is "Documents", not "Identity"
          null   | null | ["template"] | ["width"]   | fields is ["width"], not ["template"]
          """)
  void aDemoManifestMustMakeExactlyTheContractsDemoCalls(
      String added, String dropped, String from, String to, String problem) throws Exception {
    List<String> calls = new ArrayList<>(DEMO_CALLS);
    if (added != null) {
      calls.add(demoCall("render().pdf()", "GET", added, "Render", ""));
    }
    if (dropped != null) {
      calls.removeIf(call -> call.contains("\"" + dropped + "\""));
    }
    if (from != null) {
      calls.replaceAll(call -> call.replace(from, to));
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
  void theScriptChecksFailWithoutAContract(String path) {
    for (ThrowingCallable check :
        List.<ThrowingCallable>of(
            () -> ContractSuite.checkDemoManifest(path, dir),
            () -> ContractSuite.checkDocs(path, dir, github()))) {
      assertThatThrownBy(check)
          .isInstanceOf(AssertionError.class)
          .hasMessageContaining("POLI_CONTRACT is not set");
    }
  }

  private static void git(Path repository, String... arguments) throws Exception {
    List<String> command =
        new ArrayList<>(
            List.of(
                "git", "-c", "user.name=t", "-c", "user.email=t@t", "-c", "commit.gpgsign=false"));
    command.addAll(List.of(arguments));
    ContractSuite.run(repository, Map.of(), command.toArray(String[]::new));
  }

  /** The routes the check script asks of the docs whatever the contract lists. */
  private static final String FIXED_ROUTES = "\nPOST /render/file\nGET /errors/not-found\n";

  /**
   * A tag of a local stand-in for the contract mirror, as the pin line that names it: the check
   * asks the mirror whether the pin's label tags the pinned commit, and for that commit's contract.
   */
  private String mirrorPin(String label) throws Exception {
    Path mirror = Files.createDirectories(dir.resolve("github/poli-page/api-contract"));
    git(mirror, "init", "--quiet");
    Files.writeString(mirror.resolve("contract.json"), DEMO_CONTRACT_ME);
    git(mirror, "add", "-A");
    git(mirror, "commit", "--quiet", "--allow-empty", "-m", label);
    git(mirror, "tag", label);
    return ContractSuite.run(mirror, Map.of(), "git", "rev-parse", "HEAD").trim()
        + " "
        + label
        + "\n";
  }

  /** Where the check finds the stand-in in place of GitHub. */
  private String github() {
    return dir.resolve("github").toUri().toString();
  }

  /** A committed integration repository whose README and docs page hold these texts. */
  private Path repository(String readme, String page) throws Exception {
    Path repository = Files.createDirectory(dir.resolve("repository"));
    Files.createDirectories(repository.resolve("docs/src/content/docs"));
    // The script takes a repository with an example-app folder for an integration.
    Files.writeString(
        Files.createDirectories(repository.resolve("example-app")).resolve("README.md"), "");
    Files.writeString(repository.resolve("README.md"), readme + FIXED_ROUTES);
    Files.writeString(repository.resolve("docs/src/content/docs/api.mdx"), page + FIXED_ROUTES);
    Files.writeString(repository.resolve("api-contract.pin"), mirrorPin("v0.1.0"));
    Files.writeString(repository.resolve("CHANGELOG.md"), "## [Unreleased]\n\n- Contract v0.1.\n");
    git(repository, "init", "--quiet");
    git(repository, "add", "-A");
    git(repository, "commit", "--quiet", "-m", "one");
    git(repository, "commit", "--quiet", "--allow-empty", "-m", "two");
    return repository;
  }

  @ParameterizedTest(name = "README {0}, docs {1}, shallow {2}: {3}")
  @CsvSource(
      delimiter = '|',
      nullValues = "null",
      textBlock =
          """
          GET /me | GET /me | false | null
          GET /me | GET /me | true  | null
          nothing | GET /me | false | README.md: GET /me is not documented
          GET /me | nothing | true  | docs/src/content/docs: GET /me is not documented
          """)
  void everyDemoRouteMustBeInTheReadmeAndTheDocs(
      String readme, String page, boolean shallow, String problem) throws Exception {
    Path repository = repository(readme, page);
    if (shallow) {
      Path clone = dir.resolve("clone");
      git(dir, "clone", "--quiet", "--depth", "1", repository.toUri().toString(), clone.toString());
      repository = clone;
    }
    Path contract = Files.writeString(dir.resolve("contract.json"), DEMO_CONTRACT_ME);
    // A relative path still names the contract, though the script runs in the repository.
    String contractPath = Path.of("").toAbsolutePath().relativize(contract).toString();
    Path checked = repository;

    ThrowingCallable check = () -> ContractSuite.checkDocs(contractPath, checked, github());

    if (problem == null) {
      assertThatCode(check).doesNotThrowAnyException();
    } else {
      assertThatThrownBy(check).isInstanceOf(AssertionError.class).hasMessageContaining(problem);
    }
  }

  /** The release steps empty "Unreleased" before the new version has its tag. */
  @ParameterizedTest(name = "0.2.0 section {0}: {1}")
  @CsvSource(
      nullValues = "null",
      textBlock =
          """
          true,  null
          false, CHANGELOG.md: api-contract.pin moved since v0.1.0
          """)
  void aMovedPinNeedsAnEntryThatTheReleaseCommitStillHas(boolean versionSection, String problem)
      throws Exception {
    Path repository = repository("GET /me", "GET /me");
    git(repository, "tag", "v0.1.0");
    Files.writeString(repository.resolve("api-contract.pin"), mirrorPin("v0.2.0"));
    Files.writeString(
        repository.resolve("CHANGELOG.md"),
        "## [Unreleased]\n\n"
            + (versionSection ? "## [0.2.0]\n\n- Contract v0.2.\n\n" : "")
            + "## [0.1.0]\n\n- First.\n");
    git(repository, "commit", "--quiet", "-a", "-m", "release");
    Path contract = Files.writeString(dir.resolve("contract.json"), DEMO_CONTRACT_ME);

    ThrowingCallable check =
        () -> ContractSuite.checkDocs(contract.toString(), repository, github());

    if (problem == null) {
      assertThatCode(check).doesNotThrowAnyException();
    } else {
      assertThatThrownBy(check).isInstanceOf(AssertionError.class).hasMessageContaining(problem);
    }
  }

  @ParameterizedTest(name = "format {0}, case kind {1}")
  @CsvSource(
      textBlock =
          """
          4, impl,  unsupported contract formatVersion 4
          6, other, unknown kind 'other'
          6, sdk,   has no impl case
          """)
  void anUnusableContractFails(int formatVersion, String kind, String message) throws IOException {
    String path = contract(formatVersion, "{\"id\": \"a.case\", \"kind\": \"" + kind + "\"}");

    assertThatThrownBy(() -> suite(path))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(message);
  }
}
