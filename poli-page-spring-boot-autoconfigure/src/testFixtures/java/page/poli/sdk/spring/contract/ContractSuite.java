package page.poli.sdk.spring.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DynamicTest;
import page.poli.sdk.spring.TestKeys;

/**
 * Runs the {@code impl} cases of the Poli Page API contract against an example app.
 *
 * <p>The contract is the file at {@code POLI_CONTRACT} (CI sets it from the commit {@code
 * api-contract.pin} names). Without it the suite fails. Every {@code impl} case must pass: the last
 * test compares the ids that passed with the contract's {@code impl} ids.
 *
 * <p>{@link #checkDemoManifest(Path)} holds an app's demo manifest to the contract's demo routes
 * and the repository's demo kits to the contract's, and {@link #checkDocs()} holds the repository's
 * documentation to them.
 */
public final class ContractSuite {

  /** The API key the app's SDK must be configured with: a well-formed {@code pp_sandbox_} key. */
  public static final String API_KEY = TestKeys.SANDBOX_KEY;

  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([^}]*)}}");
  private static final Pattern HTTP_DATE = Pattern.compile("httpDate\\+(\\d+)");
  private static final DateTimeFormatter HTTP_DATE_FORMAT =
      DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
  private static final Pattern UUID_V4 =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
  private static final Set<String> EXPECT_KEYS =
      Set.of("status", "location", "contentType", "json", "text", "base64", "requests");
  private static final Set<String> REQUEST_KEYS =
      Set.of("method", "path", "auth", "idempotencyKey", "json");

  private static final Pattern PIN = Pattern.compile("([0-9a-f]{40}) v[0-9][0-9A-Za-z.-]*");
  private static final String CHECK_SCRIPT_URL =
      "https://raw.githubusercontent.com/poli-page/api-contract/%s/check-consumer.py";
  private static Path checkScript;

  /** The answer of the app under test to a case's {@code request}. */
  public record AppAnswer(int status, String location, String contentType, byte[] body) {}

  /** Sends a case's {@code request} to the app under test through the framework's test client. */
  @FunctionalInterface
  public interface App {
    /**
     * @param method the HTTP method
     * @param path the path, query included
     * @return the app's answer
     * @throws Exception when the client fails
     */
    AppAnswer send(String method, String path) throws Exception;
  }

  private ContractSuite() {}

  /**
   * One test per {@code impl} case of the contract at {@code POLI_CONTRACT}, then one that fails
   * unless every case passed. A case scripts the server, sends its request to the app, and compares
   * the app's answer and the SDK's requests with its {@code expect}.
   *
   * @param server the server the app's SDK points at
   * @param app the app under test
   * @return the tests, in the order they must run
   * @throws AssertionError when the contract is missing or cannot be used
   */
  public static List<DynamicTest> tests(ContractMockServer server, App app) {
    return tests(System.getenv("POLI_CONTRACT"), server, app);
  }

  static List<DynamicTest> tests(String contractPath, ContractMockServer server, App app) {
    List<String> implIds = new ArrayList<>();
    List<String> passed = new ArrayList<>();
    List<DynamicTest> tests = new ArrayList<>();
    for (JsonNode implCase : implCases(contractPath)) {
      String id = implCase.get("id").asText();
      implIds.add(id);
      tests.add(
          DynamicTest.dynamicTest(
              id,
              () -> {
                runCase(implCase, server, app);
                passed.add(id);
              }));
    }
    tests.add(
        DynamicTest.dynamicTest(
            "every impl case passed",
            () -> {
              List<String> missing = new ArrayList<>(implIds);
              missing.removeAll(passed);
              if (!missing.isEmpty()) {
                throw new AssertionError("impl cases that did not pass: " + missing);
              }
            }));
    return tests;
  }

  /**
   * Fails unless the demo manifest makes exactly the contract's demo calls, both ways: its {@code
   * implDemo} routes, the file helper's and {@code GET /errors/not-found}, each with its group and
   * fields, and every {@code poli-demo/} directory git tracks holds the contract's demo kit. The
   * check is the contract repository's {@code check-consumer.py manifest}, downloaded at the commit
   * {@code api-contract.pin} names and run against the contract at {@code POLI_CONTRACT}. It needs
   * {@code curl}, {@code python3}, {@code git} and the network.
   *
   * @param manifest the app's {@code demo-manifest.json}
   * @throws AssertionError listing each call or demo kit that does not match the contract
   * @throws IOException when a command cannot be started
   * @throws InterruptedException when interrupted while a command runs
   */
  public static void checkDemoManifest(Path manifest) throws IOException, InterruptedException {
    checkDemoManifest(System.getenv("POLI_CONTRACT"), manifest);
  }

  static void checkDemoManifest(String contractPath, Path manifest)
      throws IOException, InterruptedException {
    requireContract(contractPath);
    run(
        Path.of(""),
        Map.of("POLI_CONTRACT", contractPath),
        "python3",
        "-I",
        checkScript().toString(),
        "manifest",
        manifest.toString());
  }

  /**
   * Fails unless the repository's {@code README.md} and docs pages name every {@code implDemo}
   * route of the contract, {@code POST /render/file} and {@code GET /errors/not-found}, its
   * CHANGELOG has an "Unreleased" entry, or an entry for a version not tagged yet, naming the
   * contract version when {@code api-contract.pin} moved since the last release. The check is
   * {@code check-consumer.py docs}, fetched and run as for {@link #checkDemoManifest(Path)}. It
   * reads the release tags, so it first fetches the history and the tags of a shallow clone, and
   * then also needs {@code git}.
   *
   * @throws AssertionError listing each thing that is not documented
   * @throws IOException when a command cannot be started
   * @throws InterruptedException when interrupted while a command runs
   */
  public static void checkDocs() throws IOException, InterruptedException {
    checkDocs(System.getenv("POLI_CONTRACT"), repositoryRoot(), "https://github.com");
  }

  static void checkDocs(String contractPath, Path repository, String github)
      throws IOException, InterruptedException {
    requireContract(contractPath);
    String shallow = run(repository, Map.of(), "git", "rev-parse", "--is-shallow-repository");
    if (shallow.trim().equals("true")) {
      run(repository, Map.of(), "git", "fetch", "--unshallow", "--tags", "--force");
    }
    // The script runs in the repository, where a relative contract path would name another file.
    run(
        repository,
        Map.of(
            "POLI_CONTRACT",
            Path.of(contractPath).toAbsolutePath().toString(),
            "POLI_GITHUB_URL",
            github),
        "python3",
        "-I",
        checkScript().toString(),
        "docs");
  }

  /**
   * Fails unless the pin's label tags the pinned commit on the contract mirror, and {@code
   * sdk.pin}'s sdk-java commit pins that same contract. The check is {@code check-consumer.py
   * pins}, fetched as for {@link #checkDemoManifest(Path)}; it also needs {@code git}.
   *
   * @throws AssertionError listing each pin that does not match
   * @throws IOException when a command cannot be started
   * @throws InterruptedException when interrupted while a command runs
   */
  public static void checkPins() throws IOException, InterruptedException {
    run(
        repositoryRoot(),
        Map.of(),
        "python3",
        "-I",
        checkScript().toString(),
        "pins",
        "--sdk",
        "poli-page/sdk-java");
  }

  /** The script's URL at the commit that the pin's first line names, never at a tag or branch. */
  static String checkScriptUrl(String pin) {
    Matcher m = PIN.matcher(pin);
    if (!m.matches()) {
      throw new AssertionError(
          "api-contract.pin: the first line must be '<40-hex commit> vX.Y.Z', not '" + pin + "'");
    }
    return CHECK_SCRIPT_URL.formatted(m.group(1));
  }

  /** The check script, downloaded once per test run. */
  private static synchronized Path checkScript() throws IOException, InterruptedException {
    if (checkScript == null) {
      String pin =
          Files.readString(repositoryRoot().resolve("api-contract.pin"))
              .lines()
              .findFirst()
              .orElse("");
      Path script = Files.createTempFile("check-consumer", ".py");
      script.toFile().deleteOnExit();
      run(
          Path.of(""),
          Map.of(),
          "curl",
          "-fsSL",
          "--retry",
          "12",
          "--retry-delay",
          "5",
          "--retry-max-time",
          "90",
          "-o",
          script.toString(),
          checkScriptUrl(pin));
      checkScript = script;
    }
    return checkScript;
  }

  /** Tests run in their module's folder; the pin is at the repository root. */
  private static Path repositoryRoot() {
    Path root = Path.of("").toAbsolutePath();
    while (root != null && !Files.isRegularFile(root.resolve("api-contract.pin"))) {
      root = root.getParent();
    }
    if (root == null) {
      throw new AssertionError("api-contract.pin is not in this folder or one above it");
    }
    return root;
  }

  /** Runs a command in a folder: returns what it printed, and fails with it unless it exits 0. */
  static String run(Path directory, Map<String, String> environment, String... command)
      throws IOException, InterruptedException {
    ProcessBuilder builder =
        new ProcessBuilder(command)
            .directory(directory.toAbsolutePath().toFile())
            .redirectErrorStream(true);
    // Set inside a git hook, these would point git at another repository than the folder's.
    builder.environment().keySet().removeAll(Set.of("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE"));
    builder.environment().putAll(environment);
    Process process = builder.start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    int exit = process.waitFor();
    if (exit != 0) {
      throw new AssertionError(String.join(" ", command) + " exited with " + exit + ":\n" + output);
    }
    return output;
  }

  private static void requireContract(String path) {
    if (path == null || path.isBlank()) {
      throw new AssertionError(
          "POLI_CONTRACT is not set: point it at the contract.json of the commit api-contract.pin"
              + " names");
    }
  }

  private static List<JsonNode> implCases(String path) {
    requireContract(path);
    JsonNode contract;
    try {
      contract = JSON.readTree(Files.readAllBytes(Path.of(path)));
    } catch (IOException e) {
      throw new AssertionError("cannot read the contract at POLI_CONTRACT=" + path + ": " + e, e);
    }
    if (!contract.path("formatVersion").isInt() || contract.get("formatVersion").asInt() != 6) {
      throw new AssertionError(
          "unsupported contract formatVersion " + contract.path("formatVersion") + " (expected 6)");
    }
    List<JsonNode> implCases = new ArrayList<>();
    for (JsonNode c : contract.path("cases")) {
      String kind = c.path("kind").asText();
      if (kind.equals("impl")) {
        implCases.add(c);
      } else if (!kind.equals("sdk")) {
        throw new AssertionError(
            "case " + c.path("id").asText() + " has unknown kind '" + kind + "'");
      }
    }
    if (implCases.isEmpty()) {
      throw new AssertionError("the contract at " + path + " has no impl case");
    }
    return implCases;
  }

  private static void runCase(JsonNode rawCase, ContractMockServer server, App app)
      throws Exception {
    JsonNode c = replacePlaceholders(rawCase, server.origin());
    String id = c.get("id").asText();
    List<JsonNode> responses = new ArrayList<>();
    c.path("responses").forEach(responses::add);
    server.script(responses);

    JsonNode request = c.get("request");
    AppAnswer answer = app.send(request.get("method").asText(), request.get("path").asText());
    List<ContractMockServer.Recorded> recorded = server.requests();

    JsonNode expect = c.get("expect");
    for (Iterator<String> it = expect.fieldNames(); it.hasNext(); ) {
      String key = it.next();
      check(EXPECT_KEYS.contains(key), id, "unknown expect field '" + key + "'");
    }
    if (expect.has("status")) {
      check(
          answer.status() == expect.get("status").asInt(),
          id,
          "status " + answer.status() + ", expected " + expect.get("status"));
    }
    if (expect.has("location")) {
      String location = expect.get("location").asText();
      check(
          location.equals(answer.location()),
          id,
          "Location " + answer.location() + ", expected " + location);
    }
    if (expect.has("contentType")) {
      String expected = expect.get("contentType").asText();
      check(
          expected.equalsIgnoreCase(mediaType(answer.contentType())),
          id,
          "Content-Type " + answer.contentType() + ", expected " + expected);
    }
    if (expect.has("json")) {
      JsonNode body;
      try {
        body = JSON.readTree(answer.body());
      } catch (IOException e) {
        throw new AssertionError(id + ": the body is not JSON: " + e.getMessage(), e);
      }
      check(
          expect.get("json").equals(body), id, "body " + body + ", expected " + expect.get("json"));
    }
    if (expect.has("text")) {
      String body = new String(answer.body(), StandardCharsets.UTF_8);
      String expected = expect.get("text").asText();
      check(expected.equals(body), id, "body " + body + ", expected " + expected);
    }
    if (expect.has("base64")) {
      String body = Base64.getEncoder().encodeToString(answer.body());
      String expected = expect.get("base64").asText();
      check(expected.equals(body), id, "body (base64) " + body + ", expected " + expected);
    }
    if (expect.has("requests")) {
      checkRequests(id, (ArrayNode) expect.get("requests"), recorded);
    }
  }

  private static void checkRequests(
      String id, ArrayNode expected, List<ContractMockServer.Recorded> recorded) {
    check(
        recorded.size() == expected.size(),
        id,
        recorded.size()
            + " requests reached the server, expected "
            + expected.size()
            + ": "
            + recorded);
    Map<String, String> stableKeys = new HashMap<>();
    for (int i = 0; i < expected.size(); i++) {
      JsonNode want = expected.get(i);
      ContractMockServer.Recorded got = recorded.get(i);
      String where = id + ", request " + (i + 1);
      for (Iterator<String> it = want.fieldNames(); it.hasNext(); ) {
        String key = it.next();
        check(REQUEST_KEYS.contains(key), where, "unknown request field '" + key + "'");
      }
      if (want.has("method")) {
        check(
            want.get("method").asText().equals(got.method()),
            where,
            "method " + got.method() + ", expected " + want.get("method").asText());
      }
      if (want.has("path")) {
        check(
            want.get("path").asText().equals(got.target()),
            where,
            "path " + got.target() + ", expected " + want.get("path").asText());
      }
      if (want.has("json")) {
        JsonNode body;
        try {
          body = JSON.readTree(got.body());
        } catch (IOException e) {
          throw new AssertionError(where + ": the request body is not JSON: " + got.body(), e);
        }
        check(
            want.get("json").equals(body),
            where,
            "body " + got.body() + ", expected " + want.get("json"));
      }
      if (want.has("auth")) {
        String auth = want.get("auth").asText();
        String header = got.header("Authorization");
        switch (auth) {
          case "bearer" ->
              check(
                  ("Bearer " + API_KEY).equals(header),
                  where,
                  "Authorization is " + (header == null ? "absent" : "not Bearer <test key>"));
          case "none" -> check(header == null, where, "Authorization is present");
          default -> throw new AssertionError(where + ": unknown auth '" + auth + "'");
        }
      }
      if (want.has("idempotencyKey")) {
        String rule = want.get("idempotencyKey").asText();
        String key = got.header("Idempotency-Key");
        switch (rule) {
          case "stable" -> {
            check(key != null, where, "Idempotency-Key is absent");
            check(UUID_V4.matcher(key).matches(), where, key + " is not a lowercase UUID v4");
            String call = got.method() + " " + got.target();
            String first = stableKeys.putIfAbsent(call, key);
            check(
                first == null || first.equals(key),
                where,
                "Idempotency-Key " + key + " differs from the call's first attempt, " + first);
          }
          case "absent" -> check(key == null, where, "Idempotency-Key is present: " + key);
          default -> throw new AssertionError(where + ": unknown idempotencyKey '" + rule + "'");
        }
      }
    }
  }

  private static String mediaType(String contentType) {
    if (contentType == null) {
      return null;
    }
    return contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
  }

  private static void check(boolean ok, String where, String message) {
    if (!ok) {
      throw new AssertionError(where + ": " + message);
    }
  }

  private static JsonNode replacePlaceholders(JsonNode node, String origin) {
    if (node.isTextual()) {
      return new TextNode(replace(node.asText(), origin));
    }
    if (node.isArray()) {
      ArrayNode copy = JSON.createArrayNode();
      node.forEach(item -> copy.add(replacePlaceholders(item, origin)));
      return copy;
    }
    if (node.isObject()) {
      ObjectNode copy = JSON.createObjectNode();
      for (Iterator<Map.Entry<String, JsonNode>> it = node.fields(); it.hasNext(); ) {
        Map.Entry<String, JsonNode> field = it.next();
        copy.set(field.getKey(), replacePlaceholders(field.getValue(), origin));
      }
      return copy;
    }
    return node;
  }

  private static String replace(String text, String origin) {
    Matcher m = PLACEHOLDER.matcher(text);
    StringBuilder out = new StringBuilder();
    while (m.find()) {
      String name = m.group(1);
      String value;
      Matcher date = HTTP_DATE.matcher(name);
      if (name.equals("mock")) {
        value = origin;
      } else if (date.matches()) {
        value =
            HTTP_DATE_FORMAT.format(
                ZonedDateTime.now(ZoneOffset.UTC).plusSeconds(Long.parseLong(date.group(1))));
      } else {
        throw new IllegalStateException("unknown placeholder {{" + name + "}}");
      }
      m.appendReplacement(out, Matcher.quoteReplacement(Objects.requireNonNull(value)));
    }
    m.appendTail(out);
    return out.toString();
  }
}
