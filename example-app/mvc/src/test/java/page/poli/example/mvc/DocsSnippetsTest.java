package page.poli.example.mvc;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The README and the docs pages hold no Java or Kotlin of their own: they link to, or embed, files
 * that this build compiles. The docs site's build fails on a missing file or region too, but it
 * does not run when only the sources change.
 */
class DocsSnippetsTest {

  /** Tests run in their module's folder. */
  private static final Path ROOT = Path.of("../..");

  private static final Pattern CODE_FENCE =
      Pattern.compile("(?m)^\\s*(?:`{3,}|~{3,})\\s*(?:java|kotlin|kt|kts)\\b.*$");

  /** {@code import name from '@repo/<path>?raw';}: a repository file, as text. */
  private static final Pattern RAW_IMPORT =
      Pattern.compile("(?m)^import (\\w+) from '@repo/([^']+)\\?raw';$");

  /** {@code region(name, '<region>')}: the lines of one region of an imported file. */
  private static final Pattern REGION_USE = Pattern.compile("region\\((\\w+), '([^']+)'\\)");

  private static final Pattern README_LINK = Pattern.compile("]\\((example-app/[^)#]*)");

  private static String read(String file) throws IOException {
    return Files.readString(ROOT.resolve(file));
  }

  /** The README and every docs page, so that a new page is checked too. */
  private static Stream<String> pages() throws IOException {
    try (Stream<Path> files = Files.walk(ROOT.resolve("docs/src/content/docs"))) {
      return Stream.concat(
          Stream.of("README.md"),
          files
              .filter(Files::isRegularFile)
              .map(file -> ROOT.relativize(file).toString())
              .toList()
              .stream());
    }
  }

  @ParameterizedTest
  @MethodSource("pages")
  void hasNoJavaOrKotlinFence(String page) throws IOException {
    assertThat(CODE_FENCE.matcher(read(page)).results().map(MatchResult::group)).isEmpty();
  }

  /** The pages that import a repository file as text, a new one included. */
  private static Stream<String> pagesWithEmbeds() throws IOException {
    return pages()
        .filter(
            page -> {
              try {
                String text = read(page);
                return text.contains("from '@repo/") && text.contains("?raw'");
              } catch (IOException e) {
                throw new UncheckedIOException(e);
              }
            });
  }

  @ParameterizedTest
  @MethodSource("pagesWithEmbeds")
  void everyEmbeddedSnippetExists(String page) throws IOException {
    String text = read(page);
    Map<String, String> imports =
        RAW_IMPORT
            .matcher(text)
            .results()
            .collect(Collectors.toMap(m -> m.group(1), m -> m.group(2)));
    assertThat(imports).isNotEmpty();
    for (String file : imports.values()) {
      assertThat(ROOT.resolve(file)).isRegularFile();
    }
    for (MatchResult use : REGION_USE.matcher(text).results().toList()) {
      assertThat(imports).containsKey(use.group(1));
      String file = imports.get(use.group(1));
      assertThat(read(file).lines().map(String::strip))
          .as("region %s of %s", use.group(2), file)
          .containsOnlyOnce("// #region " + use.group(2), "// #endregion " + use.group(2));
    }
  }

  @Test
  void everyReadmeLinkIntoTheExampleAppsExists() throws IOException {
    assertThat(README_LINK.matcher(read("README.md")).results().map(m -> m.group(1)).toList())
        .anyMatch(link -> link.endsWith(".java"))
        .allSatisfy(link -> assertThat(ROOT.resolve(link)).exists());
  }
}
