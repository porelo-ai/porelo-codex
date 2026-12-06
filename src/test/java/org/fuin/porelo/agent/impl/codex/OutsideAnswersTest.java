package org.fuin.porelo.agent.impl.codex;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.Reader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.Yaml;

/**
 * Runs workflow steps that call an outside service against a stand-in that refuses, and holds that
 * the step's output carries the service's own answer: its status, message and Retry-After.
 */
class OutsideAnswersTest {

    private static final String INDEXED = "The package is indexed, not merely stored";

    @Test
    void aRefusedIndexReadEndsWithArtifactorysAnswer(@TempDir final Path dir) throws Exception {
        final HttpServer server =
                HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    final byte[] body =
                            "{\"errors\":[{\"status\":403,\"message\":\"marker-revoked\"}]}"
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Retry-After", "30");
                    exchange.sendResponseHeaders(403, body.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(body);
                    }
                });
        server.start();
        try {
            final List<String> steps = runs(".github/workflows/build.yml", INDEXED);
            assertThat(steps).as("the index check in the build").hasSize(1);
            copyScripts(dir);
            Files.createDirectories(dir.resolve("target"));

            final Result run =
                    run(
                            dir,
                            steps.get(0),
                            Map.of(
                                    "JF_URL",
                                    "http://127.0.0.1:" + server.getAddress().getPort(),
                                    "CHANNEL",
                                    "snapshots"));

            assertThat(run.exit()).as("exit of the step:%n%s", run.output()).isNotZero();
            assertThat(run.output())
                    .as(
                            "the step's output names Artifactory's answer, not a package missing from the index")
                    .contains("HTTP 403", "marker-revoked", "Retry-After 30 s")
                    .doesNotContain("never appeared");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aRunThatPublishesNothingSaysOnlyWhatItDid(@TempDir final Path dir) throws Exception {
        final List<String> steps = runs(".github/workflows/build.yml", "Not publishing");
        assertThat(steps).as("the step that says nothing was published").hasSize(1);

        final Result manual =
                run(
                        dir,
                        steps.get(0),
                        Map.of(
                                "EVENT", "workflow_dispatch",
                                "REF", "refs/heads/main",
                                "PUBLISH_ONLY", "true",
                                "PUBLISHES", "false"));
        assertThat(manual.exit()).as("exit on publish_only:%n%s", manual.output()).isZero();
        assertThat(manual.output())
                .as("what a publish_only run says it did")
                .contains("built here without tests (publish_only)", "nothing was attached")
                .doesNotContain("tested here", "and attached");

        final Result built =
                run(
                        dir,
                        steps.get(0),
                        Map.of(
                                "EVENT", "pull_request",
                                "REF", "refs/pull/1/merge",
                                "PUBLISH_ONLY", "false",
                                "PUBLISHES", "true"));
        assertThat(built.exit()).as("exit on an ordinary run:%n%s", built.output()).isZero();
        assertThat(built.output())
                .as("what an ordinary run says it did")
                .contains("built and tested here", "and attached to this run;")
                .doesNotContain("without tests", "nothing was attached");
    }

    private record Result(int exit, String output) {}

    /** The {@code run} text of every step of that name in the workflow, in the file's order. */
    @SuppressWarnings("unchecked")
    private static List<String> runs(final String workflow, final String name) throws IOException {
        final Map<String, Object> root;
        try (Reader reader = Files.newBufferedReader(Path.of(workflow))) {
            root = new Yaml().load(reader);
        }
        final List<String> found = new ArrayList<>();
        final Map<String, Object> jobs = (Map<String, Object>) root.get("jobs");
        for (final Object job : jobs.values()) {
            final Object steps = ((Map<String, Object>) job).get("steps");
            if (steps == null) {
                continue;
            }
            for (final Object step : (List<Object>) steps) {
                final Map<String, Object> s = (Map<String, Object>) step;
                if (name.equals(s.get("name"))) {
                    found.add((String) s.get("run"));
                }
            }
        }
        return found;
    }

    /**
     * The helpers a step sources, with pinned_pause cut to one try again so a refusal ends quickly.
     */
    private static void copyScripts(final Path dir) throws IOException {
        final Path scripts = Files.createDirectories(dir.resolve(".github/scripts"));
        Files.copy(Path.of(".github/scripts/artifactory.sh"), scripts.resolve("artifactory.sh"));
        final Path fetch = Files.createDirectories(dir.resolve(".github/actions/porelo-fetch"));
        Files.writeString(
                fetch.resolve("pinned.sh"),
                Files.readString(Path.of(".github/actions/porelo-fetch/pinned.sh"))
                        + "\npinned_pause() { [ \"$1\" -lt 2 ] && echo 0; }\n");
    }

    private static Result run(final Path dir, final String script, final Map<String, String> env)
            throws IOException, InterruptedException {
        final Path step = dir.resolve("step.sh");
        Files.writeString(step, script);
        final Path tmp = Files.createDirectories(dir.resolve("tmp"));
        final ProcessBuilder builder =
                new ProcessBuilder("bash", "--noprofile", "--norc", "-e", step.toString())
                        .directory(dir.toFile())
                        .redirectErrorStream(true);
        builder.environment().clear();
        builder.environment().put("PATH", System.getenv().getOrDefault("PATH", "/usr/bin:/bin"));
        builder.environment().put("HOME", dir.toString());
        builder.environment().put("TMPDIR", tmp.toString());
        builder.environment().put("LC_ALL", "C");
        builder.environment().putAll(env);
        final Process process = builder.start();
        final String output =
                new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(60, TimeUnit.SECONDS)).as("the step ended within 60 s").isTrue();
        return new Result(process.exitValue(), output);
    }
}
