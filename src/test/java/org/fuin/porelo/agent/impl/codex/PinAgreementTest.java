package org.fuin.porelo.agent.impl.codex;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Guards both fetched executables against partial or unfiltered pin updates, and against the build
 * of another architecture.
 *
 * <p>Each refusal is reproduced from the real files, so a change to the definition's shape breaks
 * the test instead of passing it.
 */
class PinAgreementTest {

    private static final String DEFINITION = "agent/codex.yaml";

    private static final Pattern URL =
            Pattern.compile("^\\s*-\\s*url:\\s*(\\S+)\\s*$", Pattern.MULTILINE);

    private static final Pattern SHA256 =
            Pattern.compile("^\\s*sha256:\\s*\"([^\"]*)\"\\s*$", Pattern.MULTILINE);

    /** The pom's and upstream's name of each processor, by what the JVM calls it. */
    private static final Map<String, String> PROCESSORS =
            Map.of("amd64", "x86_64", "aarch64", "aarch64");

    @Test
    void bothBuiltArtifactsAgreeWithThePom() throws IOException {
        final var definition = new CodexAgent().definition();
        assertThat(definition.version())
                .as("the version actually described by the adapter")
                .isEqualTo(property(pom(), "agent.cli.version"));
        assertThat(definition.artifacts())
                .as("the complete installation reference set")
                .extracting(artifact -> artifact.fileName())
                .containsExactly("cli.tar.gz", "helper.tar.gz");
        assertThat(problems(filtered(), pom(), processor())).isEmpty();
    }

    @Test
    void thePomPinsAnotherDigestForEachExecutableAndArchitecture() throws IOException {
        final String pom = pom();
        assertThat(
                        PROCESSORS.values().stream()
                                .flatMap(processor -> pinned(pom, processor, "sha256").stream())
                                .toList())
                .as("the digests of both executables for %s", PROCESSORS.values())
                .hasSize(4)
                .doesNotHaveDuplicates()
                .allSatisfy(digest -> assertThat(digest).matches("[0-9a-f]{64}"));
    }

    @Test
    void refusesTheDigestOfTheOtherArchitecture() throws IOException {
        final String pom = pom();
        for (int i = 0; i < 2; i++) {
            final String own = pinned(pom, processor(), "sha256").get(i);
            final String other = pinned(pom, otherProcessor(), "sha256").get(i);
            assertThat(problems(filtered().replace(own, other), pom, processor()))
                    .singleElement()
                    .asString()
                    .contains("the digests are not the ones pinned for " + processor());
        }
    }

    @Test
    void refusesTheDownloadOfTheOtherArchitecture() throws IOException {
        final String pom = pom();
        for (int i = 0; i < 2; i++) {
            final String own = pinned(pom, processor(), "url").get(i);
            final String other = pinned(pom, otherProcessor(), "url").get(i);
            assertThat(problems(filtered().replace(own, other), pom, processor()))
                    .anyMatch(
                            problem ->
                                    problem.contains(
                                            "the downloads are not the ones pinned for "
                                                    + processor()));
        }
    }

    @Test
    void refusesAnInstallStepThatNamesTheOtherArchitecture() throws IOException {
        final String definition =
                filtered()
                        .replace(
                                "\"$staging/codex-" + triple() + "\"",
                                "\"$staging/codex-" + triple(otherProcessor()) + "\"");
        assertThat(problems(definition, pom(), processor()))
                .singleElement()
                .asString()
                .contains("the definition names " + triple(otherProcessor()));
    }

    @Test
    void refusesADefinitionThatWasNeverFiltered() throws IOException {
        // The source template is exactly what a build that skipped filtering would ship.
        final String template = Files.readString(Path.of("src/main/resources", DEFINITION));
        assertThat(problems(template, pom(), processor()))
                .singleElement()
                .asString()
                .contains("filtering did not run");
    }

    /** Upstream's name of the build for the architecture this runs on, as its archives end. */
    static String triple() {
        return triple(processor());
    }

    private static String triple(final String processor) {
        return processor + "-unknown-linux-musl";
    }

    /** One sentence per way the definition is not the one the pom pins for a processor. */
    private static List<String> problems(
            final String definition, final String pom, final String processor) {
        if (definition.contains("${")) {
            return List.of("resource filtering did not run - the definition still holds a ${");
        }
        final List<String> problems = new ArrayList<>();
        final List<String> urls = all(URL, definition);
        if (!urls.equals(pinned(pom, processor, "url"))) {
            problems.add("the downloads are not the ones pinned for " + processor + ": " + urls);
        }
        final String release = "/rust-v" + property(pom, "agent.cli.version") + "/";
        final List<String> archives =
                Stream.of("codex-", "codex-code-mode-host-")
                        .map(name -> release + name + triple(processor) + ".tar.gz")
                        .toList();
        if (urls.size() != archives.size()
                || !urls.getFirst().endsWith(archives.getFirst())
                || !urls.getLast().endsWith(archives.getLast())) {
            problems.add("a download is not of " + release + " for " + processor + ": " + urls);
        }
        final List<String> digests = all(SHA256, definition);
        if (!digests.equals(pinned(pom, processor, "sha256"))) {
            problems.add("the digests are not the ones pinned for " + processor + ": " + digests);
        }
        PROCESSORS.values().stream()
                .filter(other -> !other.equals(processor))
                .map(PinAgreementTest::triple)
                .filter(definition::contains)
                .forEach(other -> problems.add("the definition names " + other));
        return problems;
    }

    /** What the pom pins for a processor, the CLI's before its helper's as the definition does. */
    private static List<String> pinned(
            final String pom, final String processor, final String what) {
        return Stream.of("cli", "helper")
                .map(name -> property(pom, "agent." + name + "." + processor + "." + what))
                .toList();
    }

    private static String processor() {
        final String processor = PROCESSORS.get(System.getProperty("os.arch"));
        assertThat(processor)
                .as("a build of the CLI for %s", System.getProperty("os.arch"))
                .isNotNull();
        return processor;
    }

    private static String otherProcessor() {
        return PROCESSORS.values().stream()
                .filter(other -> !other.equals(processor()))
                .findFirst()
                .orElseThrow();
    }

    private static List<String> all(final Pattern pattern, final String text) {
        return pattern.matcher(text).results().map(match -> match.group(1)).toList();
    }

    private static String property(final String pom, final String name) {
        final Matcher value =
                Pattern.compile(
                                "<"
                                        + Pattern.quote(name)
                                        + ">([^<]+)</"
                                        + Pattern.quote(name)
                                        + ">")
                        .matcher(pom);
        assertThat(value.find()).as("pom property %s", name).isTrue();
        return value.group(1);
    }

    private static String filtered() throws IOException {
        try (InputStream in =
                PinAgreementTest.class.getClassLoader().getResourceAsStream(DEFINITION)) {
            assertThat(in).as("%s on the classpath - build first", DEFINITION).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String pom() throws IOException {
        return Files.readString(Path.of("pom.xml"));
    }
}
