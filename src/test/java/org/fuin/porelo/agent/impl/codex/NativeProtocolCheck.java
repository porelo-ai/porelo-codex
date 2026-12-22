package org.fuin.porelo.agent.impl.codex;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.fuin.porelo.agent.api.Credential;
import org.fuin.porelo.agent.api.InstalledAgent;
import org.fuin.porelo.agent.api.ProviderRoute;
import org.fuin.porelo.contracts.base.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises the packaged native executable without a provider or credential. */
class NativeProtocolCheck {
    @TempDir Path directory;

    @Test
    void theNativeProtocolRetainsTheSignInAndItsRenewalAttributes() throws Exception {
        final String access = CodexCredentialExtractorTest.accessToken("42");
        Files.writeString(
                directory.resolve("auth.json"),
                CodexCredentialExtractorTest.login(access, "synthetic-refresh", "account-native"));
        try (InstalledAgent agent = nativeAgent("s")) {
            final var result = agent.extractCredential(directory);
            assertThat(result)
                    .as("the packaged native override, not a JVM-only extractor")
                    .isPresent();
            final Credential credential = result.orElseThrow();
            assertThat(credential.type())
                    .as("the wire preserves OAuth rather than an API key")
                    .isEqualTo(CodexCredentialExtractor.OAUTH);
            assertThat(credential.secret())
                    .as("the wire carries the intended synthetic access token")
                    .isEqualTo(access);
            assertThat(credential.attributes())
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
        }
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
        try (InstalledAgent agent = nativeAgent("s-definition")) {
            final var definition = agent.definition();
            assertThat(definition.artifacts())
                    .as("both pinned executables survive native resource inclusion")
                    .hasSize(2);
            assertThat(definition.name())
                    .as("the installed adapter identifies itself")
                    .isEqualTo("codex");
            final var provider = definition.provider();
            assertThat(provider)
                    .as("Porelo must create a URL broker for the Responses dialect")
                    .isNotNull();
            assertThat(provider.defaultProvider()).as("default provider").isEqualTo("chatgpt");
            assertThat(provider.dialect()).as("Responses wire dialect").isEqualTo("openai");
            assertThat(provider.endpoint())
                    .as("broker endpoint shape")
                    .isEqualTo(ProviderRoute.Endpoint.URL);
            assertThat(provider.addsPath()).as("base URL carries the dialect path").isFalse();
            assertThat(provider.socketEnvironment()).as("no socket variable").isNull();
            assertThat(provider.baseUrlEnvironment()).as("no base URL variable").isNull();
            assertThat(provider.dialects()).as("no second dialect").isEmpty();
            assertThat(provider.knows()).as("no provider named as known").isEmpty();
            assertThat(definition.refusedDomains())
                    .as("the configured refusal must survive native resource inclusion")
                    .containsExactly("ab.chatgpt.com");
        }
    }

    private InstalledAgent nativeAgent(final String sockets) {
        return new InstalledAgent(
                Path.of(System.getProperty("porelo.native.binary")), directory.resolve(sockets));
    }
}
