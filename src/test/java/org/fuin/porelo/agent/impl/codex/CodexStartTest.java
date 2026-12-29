package org.fuin.porelo.agent.impl.codex;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * Harm: a Codex that does not start, starts with other arguments than asked, or opens without the
 * session a message is queued for. The script is the one the image's root part writes.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class CodexStartTest {

    private static final String ID = "01a2c2b5-d249-7013-8d76-ebbdb73691b4";

    private static final String REAL = "/usr/local/libexec/codex/codex";

    private static final String START = "/usr/local/bin/codex";

    /** As Porelo opens a window. */
    private static final List<String> WINDOW =
            List.of(
                    "--dangerously-bypass-approvals-and-sandbox",
                    "--no-daemon",
                    "--model",
                    "gpt-5.4-nano",
                    "-c",
                    "model_reasoning_effort=low");

    /** An app-server that answers as Codex 0.180.0 does, a notice in between. */
    private static final String ANSWERS =
            """
            while read -r line; do
                echo "$line" >> "$(dirname "$0")/asked"
                case $line in
                    *'"id":1,'*) echo '{"id":1,"result":{}}' ;;
                    *'"id":2,'*)
                        echo '{"method":"thread/started","params":{}}'
                        echo '{"id":2,"result":{"thread":{"id":"%s","name":null}}}'
                        ;;
                    *'"id":3,'*) echo '{"id":3,"result":{}}' ;;
                esac
            done
            """
                    .formatted(ID);

    @TempDir Path dir;

    private Path start;

    @BeforeEach
    void writeTheScriptAsTheImageDoes() throws Exception {
        final List<String> root = new CodexAgent().imageLayer().asRoot();
        final String layer = String.join("\n", root);
        final int from = layer.indexOf("RUN printf");
        final String last = "chmod 0755 " + START;
        final String run =
                layer.substring(from + "RUN ".length(), layer.indexOf(last, from) + last.length());
        start = dir.resolve("start");
        final Process written =
                new ProcessBuilder("/bin/sh", "-c", run.replace(START, start.toString())).start();
        assertThat(ended(written)).as("the image's step runs").isEmpty();
        assertThat(written.exitValue()).isZero();
        assertThat(start).isExecutable();
        Files.writeString(
                start,
                Files.readString(start)
                        .replace("codex=" + REAL, "codex=" + dir.resolve("codex"))
                        .replace("timeout -k 1 10 ", "timeout -k 1 1 "));
        assertThat(Files.readString(start)).as("both are in it").doesNotContain(REAL, "1 10 ");
    }

    @Test
    void opensTheWindowOnASessionMadeBefore() throws Exception {
        codex(ANSWERS);

        assertThat(window(WINDOW)).isEqualTo(words(with(WINDOW, "resume", ID)));
        assertThat(dir.resolve("asked"))
                .content()
                .as("the session has the window's model, and naming it writes its file")
                .contains(
                        """
                        "method":"thread/start","params":{"cwd":"/workspace","model":"gpt-5.4-nano"\
                        """,
                        """
                        "method":"thread/name/set","params":{"threadId":"%s"\
                        """
                                .formatted(ID));
    }

    @Test
    void startsWhatIsNoWindowWithoutARequestAsAsked() throws Exception {
        codex(ANSWERS);

        for (final List<String> asked :
                List.of(
                        with(WINDOW, "resume", ID),
                        with(WINDOW, "Look at \"this\" & $(that)"),
                        List.of("queue", "--thread", ID, "--message", "a line"),
                        List.of("--version"))) {
            assertThat(window(asked)).as("asked with %s", asked).isEqualTo(words(asked));
        }
        final List<String> headless =
                with(List.of(start.toString()), WINDOW.toArray(String[]::new));
        assertThat(ended(new ProcessBuilder(headless).start()))
                .as("without a terminal")
                .isEqualTo(words(WINDOW));
        assertThat(dir.resolve("asked")).as("no session is made for any").doesNotExist();
    }

    @Test
    void startsCodexAsAskedWhenNoSessionCanBeMade() throws Exception {
        for (final String server :
                List.of(
                        "exit 1",
                        "exec sleep 30",
                        "trap '' TERM; exec sleep 30",
                        ANSWERS.replace("\"result\":{\"thread\"", "\"error\":{\"thread\""),
                        ANSWERS.replace(ID, "$(x)"),
                        ANSWERS.replace("\"id\":3,\"result\"", "\"id\":3,\"error\""))) {
            codex(server);
            final long began = System.nanoTime();
            assertThat(window(WINDOW)).as("app-server: %s", server).isEqualTo(words(WINDOW));
            assertThat(Duration.ofNanos(System.nanoTime() - began))
                    .as("the window does not wait for app-server: %s", server)
                    .isLessThan(Duration.ofSeconds(15));
        }
    }

    private void codex(final String server) throws Exception {
        final Path codex =
                Files.writeString(
                        dir.resolve("codex"),
                        "#!/bin/sh\nif [ \"$1\" = app-server ]; then\n"
                                + server
                                + "\nexit\nfi\nprintf '[%s]' \"$@\"\n");
        assertThat(codex.toFile().setExecutable(true)).isTrue();
    }

    /** Runs the start at a terminal, which {@code script} gives it. */
    private String window(final List<String> arguments) throws Exception {
        final String command =
                Stream.concat(Stream.of(start.toString()), arguments.stream())
                        .map(word -> "'" + word + "'")
                        .collect(Collectors.joining(" "));
        return ended(new ProcessBuilder("script", "-qec", command, "/dev/null").start());
    }

    private static List<String> with(final List<String> words, final String... more) {
        final List<String> all = new ArrayList<>(words);
        all.addAll(List.of(more));
        return all;
    }

    private static String words(final List<String> arguments) {
        return arguments.stream().map(word -> "[" + word + "]").collect(Collectors.joining());
    }

    private static String ended(final Process process) throws Exception {
        process.getOutputStream().close();
        final String out = new String(process.getInputStream().readAllBytes(), UTF_8);
        assertThat(process.waitFor(20, TimeUnit.SECONDS)).as("the start ends").isTrue();
        return out.strip();
    }
}
