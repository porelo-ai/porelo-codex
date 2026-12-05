package org.fuin.porelo.agent.impl.codex;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.fuin.porelo.agent.api.AgentProtocol;
import org.fuin.porelo.agent.api.Credential;
import org.fuin.porelo.wire.Json;
import org.fuin.porelo.wire.varlink.VarlinkClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises the packaged native executable without a provider or credential. */
class NativeProtocolCheck {
    private static final Duration DEADLINE = Duration.ofSeconds(15);

    @TempDir Path directory;

    @Test
    void theNativeProtocolRetainsTheSignInAndItsRenewalAttributes() throws Exception {
        final String access = CodexCredentialExtractorTest.accessToken("42");
        Files.writeString(
                directory.resolve("auth.json"),
                CodexCredentialExtractorTest.login(access, "synthetic-refresh", "account-native"));
        withNativeAgent(
                client -> {
                    final Map<String, Object> result =
                            client.call(
                                    AgentProtocol.EXTRACT_CREDENTIAL,
                                    Map.of("configDirectory", directory.toString()),
                                    DEADLINE);
                    assertThat(result.get("found"))
                            .as("the packaged native override, not a JVM-only extractor")
                            .isEqualTo(true);
                    assertThat(result.get("type"))
                            .as("the wire preserves OAuth rather than an API key")
                            .isEqualTo(CodexCredentialExtractor.OAUTH);
                    assertThat(result.get("secret"))
                            .as("the wire carries the intended synthetic access token")
                            .isEqualTo(access);
                    assertThat(result.get("attributes"))
                            .as("vault routing and renewal need the complete native result")
                            .isEqualTo(
                                    Map.of(
                                            Credential.REFRESH_TOKEN,
                                            "synthetic-refresh",
                                            Credential.EXPIRES_AT,
                                            "42000",
                                            Credential.TOKEN_URL,
                                            "https://auth.openai.com/oauth/token",
                                            Credential.CLIENT_ID,
                                            "app_EMoamEEZ73f0CkXaXp7hrann",
                                            "account_id",
                                            "account-native"));
                });
    }

    @Test
    void theNativeExecutableDescribesItsServiceAndServesBothInstallArtifacts() throws Exception {
        final Path binary = Path.of(System.getProperty("porelo.native.binary"));
        final Process process =
                new ProcessBuilder(binary.toString(), "describe").redirectErrorStream(true).start();
        try {
            assertThat(process.waitFor(15, TimeUnit.SECONDS))
                    .as("native describe must not hang")
                    .isTrue();
            final String output =
                    new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.exitValue()).as("native describe: %s", output).isZero();
            final Object parsed = Json.parse(output);
            assertThat(parsed).as("the published protocol envelope").isInstanceOf(Map.class);
            final Map<?, ?> envelope = (Map<?, ?>) parsed;
            assertThat(envelope)
                    .as(
                            "the native describe names the same service, functions and kinds as the"
                                    + " JVM")
                    .isEqualTo(Json.parse(Json.write(new CodexAgent().describe().asMap())));
        } finally {
            process.destroyForcibly();
            process.waitFor();
        }
        withNativeAgent(
                client -> {
                    final Map<String, Object> answer =
                            client.call(AgentProtocol.DEFINITION, Map.of(), DEADLINE);
                    assertThat(answer.get("definition"))
                            .as("the Definition function reads its resource in a native image")
                            .isInstanceOf(Map.class);
                    final Map<?, ?> definition = (Map<?, ?>) answer.get("definition");
                    assertThat(definition.get("artifacts"))
                            .as("both pinned executables survive native resource inclusion")
                            .isInstanceOf(List.class);
                    assertThat((List<?>) definition.get("artifacts"))
                            .as("the complete declared install set")
                            .hasSize(2);
                    assertThat(definition.get("name"))
                            .as("the installed adapter identifies itself")
                            .isEqualTo("codex");
                    assertThat(definition.get("provider"))
                            .as("Porelo must create a URL broker for the Responses dialect")
                            .isEqualTo(
                                    Map.of(
                                            "default", "chatgpt",
                                            "dialect", "openai",
                                            "endpoint", "url",
                                            "addsPath", false));
                    assertThat(definition.get("refusedDomains"))
                            .as("the configured refusal must survive native resource inclusion")
                            .isEqualTo(List.of("ab.chatgpt.com"));
                });
    }

    private void withNativeAgent(final Consumer<VarlinkClient> check) throws Exception {
        final Path socket = directory.resolve("native.sock");
        final Path output = directory.resolve("native.log");
        final Process process =
                new ProcessBuilder(
                                System.getProperty("porelo.native.binary"),
                                "serve",
                                socket.toString())
                        .redirectErrorStream(true)
                        .redirectOutput(output.toFile())
                        .start();
        try {
            final long until = System.nanoTime() + DEADLINE.toNanos();
            String said = Files.readString(output);
            while (!said.startsWith("ready ") && process.isAlive() && System.nanoTime() < until) {
                Thread.sleep(10);
                said = Files.readString(output);
            }
            assertThat(said)
                    .as("the native service must become ready within %s", DEADLINE)
                    .startsWith("ready ");
            try (VarlinkClient client = new VarlinkClient(socket, DEADLINE)) {
                check.accept(client);
            }
        } finally {
            process.destroyForcibly();
            assertThat(process.waitFor(DEADLINE.toMillis(), TimeUnit.MILLISECONDS))
                    .as("the native service must stop within %s", DEADLINE)
                    .isTrue();
        }
    }
}
