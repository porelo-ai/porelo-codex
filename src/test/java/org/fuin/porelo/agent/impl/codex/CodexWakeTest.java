package org.fuin.porelo.agent.impl.codex;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.fuin.porelo.agent.api.ContainerFile;
import org.fuin.porelo.agent.api.SetupContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Harm: a line queued where nobody reads it, or reported as handed over without a session. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class CodexWakeTest {

    private static final String LINE = "A message waits - read it; \"now\" & $(echo x)";

    @TempDir Path home;

    private final List<Process> holders = new ArrayList<>();

    @AfterEach
    void endHolders() {
        holders.forEach(Process::destroy);
    }

    @Test
    void theDefinitionNamesTheCommandTheSetupWrites() {
        assertThat(new CodexAgent().definition().wakeCommandFor(LINE))
                .as("through sh, since the file carries no mode, and the line as one argument")
                .containsExactly("/bin/sh", CodexWake.COMMAND, LINE);
        assertThat(
                        new CodexContainerSetup()
                                .files(new SetupContext("", "api-key", "/workspace", "", "p")))
                .as("a command that is not in the container would leave the agent asleep")
                .contains(ContainerFile.of(CodexWake.COMMAND, CodexWake.script()));
    }

    @Test
    void queuesTheLineForTheSessionAPersonSees() throws Exception {
        session("attended", "\"cli\"", 1);
        // Newer, as a subagent's session is while its parent waits for it.
        session("child", "{\"subagent\":{\"thread_spawn\":{}}}", 2);

        final Ended wake = wake();

        assertThat(wake.code()).as(wake.err()).isZero();
        assertThat(wake.out())
                .as("one argument each, the line unchanged")
                .isEqualTo("[queue][--thread][attended][--message][" + LINE + "]");
    }

    @Test
    void failsAndSaysWhyBeforeTheFirstTurn() throws Exception {
        // The lock stands from the start; the session's file comes with its first turn.
        lock("attended", 1);

        final Ended wake = wake();

        assertThat(wake.code()).isEqualTo(1);
        assertThat(wake.err()).contains("no session to take the line yet");
        assertThat(wake.out()).as("codex is not called").isEmpty();
    }

    @Test
    void queuesTheLineForTheSessionTheStartMadeBeforeAnyInput() throws Exception {
        session("made", "\"vscode\"", 1);
        Files.writeString(
                home.resolve("session_index.jsonl"),
                "{\"id\":\"made\",\"thread_name\":\"porelo\",\"updated_at\":\"x\"}\n");
        // Newer, as one the agent has an app-server of its own make, which no window shows.
        session("hidden", "\"vscode\"", 2);

        final Ended wake = wake();

        assertThat(wake.code()).as(wake.err()).isZero();
        assertThat(wake.out()).as("the window shows that session").contains("[made]");
    }

    @Test
    void passesOverASessionThatNoLongerRuns() throws Exception {
        session("attended", "\"cli\"", 1);
        session("crashed", "\"cli\"", 2);
        holders.removeLast().destroy();
        released("crashed");

        assertThat(wake().out())
                .as("a line queued for a crashed session is never read")
                .contains("[attended]");
    }

    @Test
    void givesNoOlderSessionTheLineOfOneThatHasNotBegun() throws Exception {
        session("older", "\"cli\"", 1);
        lock("attended", 2);

        final Ended wake = wake();

        assertThat(wake.code()).isEqualTo(1);
        assertThat(wake.out()).as("codex is not called").isEmpty();
    }

    /** Holds the lock as a running Codex does: with flock(2), which Java's own locks are not. */
    private void lock(final String id, final int age) throws Exception {
        final Path locks = Files.createDirectories(home.resolve("thread-writer-locks"));
        Files.setLastModifiedTime(
                Files.writeString(locks.resolve(id + ".lock"), ""),
                FileTime.fromMillis(age * 1000L));
        holders.add(
                new ProcessBuilder(
                                "flock", "--no-fork", locks.resolve(id + ".lock").toString(), "cat")
                        .start());
        while (free(id)) {
            Thread.sleep(20);
        }
    }

    private void released(final String id) throws Exception {
        while (!free(id)) {
            Thread.sleep(20);
        }
    }

    private boolean free(final String id) throws Exception {
        final Path lock = home.resolve("thread-writer-locks").resolve(id + ".lock");
        return new ProcessBuilder("flock", "-n", lock.toString(), "true").start().waitFor() == 0;
    }

    private void session(final String id, final String source, final int age) throws Exception {
        lock(id, age);
        Files.writeString(
                Files.createDirectories(home.resolve("sessions/2026/01/02"))
                        .resolve("rollout-2026-01-02T03-04-05-" + id + ".jsonl"),
                "{\"type\":\"session_meta\",\"payload\":{\"id\":\""
                        + id
                        + "\",\"source\":"
                        + source
                        + "}}\n");
    }

    private Ended wake() throws Exception {
        final Path codex =
                Files.writeString(
                        Files.createDirectories(home.resolve("bin")).resolve("codex"),
                        "#!/bin/sh\nprintf '[%s]' \"$@\"\n");
        assertThat(codex.toFile().setExecutable(true)).isTrue();
        final Path script = Files.writeString(home.resolve("wake"), CodexWake.script());
        final ProcessBuilder builder = new ProcessBuilder("/bin/sh", script.toString(), LINE);
        builder.environment().put("CODEX_HOME", home.toString());
        builder.environment()
                .merge("PATH", codex.getParent().toString(), (old, bin) -> bin + ":" + old);
        return ended(builder.start());
    }

    private record Ended(int code, String out, String err) {}

    private static Ended ended(final Process process) throws Exception {
        final String out = new String(process.getInputStream().readAllBytes(), UTF_8);
        final String err = new String(process.getErrorStream().readAllBytes(), UTF_8);
        assertThat(process.waitFor(20, TimeUnit.SECONDS)).as("the script ends").isTrue();
        return new Ended(process.exitValue(), out, err);
    }
}
