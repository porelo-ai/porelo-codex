package org.fuin.porelo.agent.impl.codex;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.fuin.porelo.agent.api.AgentException;
import org.fuin.porelo.agent.api.ContainerFile;
import org.fuin.porelo.agent.api.ContainerSetup;
import org.fuin.porelo.agent.api.SetupContext;
import org.fuin.porelo.wire.Json;
import org.fuin.porelo.wire.LimitFactors;

/**
 * Points Codex's task-local Responses provider at the broker using only its task token, and holds
 * the task to the subagents it allows.
 *
 * <p><strong>No subagent is a hook.</strong> Measured on 0.163.0: the feature switches leave {@code
 * spawn_agent} offered and a subagent starting, and {@code agents.max_depth} does not hold; a
 * {@code PreToolUse} hook answering deny does. Codex runs a hook only once trusted, and records
 * that as the hash of the hook's normalized form under a key of its file, its event and its place.
 * Written here ahead of the task, read in 0.163.0's {@code hooks/src/engine/discovery.rs}, so
 * {@code --dangerously-bypass-hook-trust}, which also runs any hook a project brings, is not
 * passed. If a pin changes the hash, the hook silently does not run; the scenario in {@code
 * session.feature} sees that.
 *
 * <p><strong>Skills are hidden, not off.</strong> Measured on 0.163.0: {@code include_instructions}
 * false leaves them out of the agent's instructions; a skill's file can still be read through the
 * shell.
 */
public final class CodexContainerSetup implements ContainerSetup {
    private static final Pattern BEARER = Pattern.compile("[A-Za-z0-9._~+/-]+=*");

    static final String CONFIG = "/home/agent/.codex/config.toml";
    static final String HOOKS = "/home/agent/.codex/hooks.json";

    /** The hook sees namespace and name joined; {@code spawn_agent} alone never fires. */
    private static final String MATCHER = "collaborationspawn_agent";

    /** Inline, since a {@link ContainerFile} carries no executable bit. */
    private static final String DENY =
            "cat >/dev/null; printf '%s' '{\"hookSpecificOutput\":{\"hookEventName\":\"PreToolUse\","
                    + "\"permissionDecision\":\"deny\","
                    + "\"permissionDecisionReason\":\"this task allows no subagents\"}}'";

    /** How long the deny hook may take on a machine of ordinary speed. */
    private static final Duration HOOK_TIMEOUT = Duration.ofSeconds(10);

    private final long timeoutSeconds;

    /** Creates a container setup with every time limit at its default. */
    public CodexContainerSetup() {
        this(LimitFactors.DEFAULT);
    }

    /**
     * Creates a container setup whose time limits follow the factors Porelo gave.
     *
     * @param limits The factors; the deny hook's timeout follows {@code machines}.
     */
    public CodexContainerSetup(LimitFactors limits) {
        // The hook file takes whole seconds; rounded up, so a factor never shortens the default.
        timeoutSeconds = Math.ceilDiv(limits.machines(HOOK_TIMEOUT).toMillis(), 1000L);
    }

    /**
     * Returns the normalized form of the hook that Codex hashes: sorted keys, no spaces.
     *
     * @return The text its hash is taken of.
     */
    private String hookIdentity() {
        final Map<String, Object> handler = new LinkedHashMap<>();
        handler.put("async", Boolean.FALSE);
        handler.put("command", DENY);
        handler.put("timeout", Long.valueOf(timeoutSeconds));
        handler.put("type", "command");
        final Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("event_name", "pre_tool_use");
        identity.put("hooks", List.of(handler));
        identity.put("matcher", MATCHER);
        return Json.write(identity);
    }

    private String hooksFile() {
        final Map<String, Object> handler = new LinkedHashMap<>();
        handler.put("type", "command");
        handler.put("command", DENY);
        handler.put("timeout", Long.valueOf(timeoutSeconds));
        final Map<String, Object> group = new LinkedHashMap<>();
        group.put("matcher", MATCHER);
        group.put("hooks", List.of(handler));
        return Json.write(Map.of("hooks", Map.of("PreToolUse", List.of(group))));
    }

    private TomlWriter settings(TomlWriter toml, int subagents) {
        toml.table("skills").value("include_instructions", false);
        if (subagents > 0) {
            return toml.table("agents").value("max_concurrent_threads_per_session", subagents);
        }
        final byte[] digest;
        try {
            digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(hookIdentity().getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new AgentException("This runtime has no SHA-256");
        }
        return toml.table("hooks", "state", HOOKS + ":pre_tool_use:0:0")
                .value("trusted_hash", "sha256:" + HexFormat.of().formatHex(digest));
    }

    private List<ContainerFile> withHook(int subagents, ContainerFile config) {
        return subagents > 0
                ? List.of(config)
                : List.of(config, ContainerFile.of(HOOKS, hooksFile()));
    }

    /** {@inheritDoc} */
    @Override
    public List<ContainerFile> files(SetupContext context) {
        final TomlWriter toml = new TomlWriter();
        if (context.endpoint().isEmpty() && context.token().isEmpty()) {
            return withHook(
                    context.subagents(),
                    ContainerFile.of(CONFIG, settings(toml, context.subagents()).write()));
        }
        validateEndpoint(context.endpoint());
        if (!BEARER.matcher(context.token()).matches()) {
            throw new AgentException(
                    "Codex needs a nonempty bearer task token without unsafe characters");
        }
        final String workspace = trustedWorkspace(context.workspace());
        toml.value("model_provider", "broker")
                .table("model_providers", "broker")
                .value("name", "Task broker")
                .value("base_url", context.endpoint())
                .value("experimental_bearer_token", context.token())
                .value("wire_api", "responses")
                .value("requires_openai_auth", false)
                .value("supports_websockets", false)
                .table("projects", workspace)
                .value("trust_level", "trusted");
        return withHook(
                context.subagents(),
                ContainerFile.secret(CONFIG, settings(toml, context.subagents()).write()));
    }

    private static String trustedWorkspace(String workspace) {
        if (!workspace.startsWith("/")
                || workspace.chars().anyMatch(Character::isISOControl)
                || List.of(workspace.substring(1).split("/", -1)).stream()
                        .anyMatch(
                                part -> part.isEmpty() || part.equals(".") || part.equals(".."))) {
            throw new AgentException(
                    "Codex needs an absolute, normalized, non-root task workspace");
        }
        return workspace;
    }

    private static void validateEndpoint(String endpoint) {
        try {
            final URI uri = new URI(endpoint);
            if (!("http".equalsIgnoreCase(uri.getScheme())
                            || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null
                    || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null
                    || uri.getRawFragment() != null
                    || uri.getPort() == 0
                    || uri.getPort() > 65535
                    || endpoint.chars()
                            .anyMatch(c -> c < 0x21 || c > 0x7e || c == '"' || c == '\\')) {
                throw new AgentException("Codex needs a plain HTTP or HTTPS broker endpoint");
            }
        } catch (URISyntaxException exception) {
            // URI diagnostics repeat input that may contain credentials or injected configuration.
            throw new AgentException("Codex needs a plain HTTP or HTTPS broker endpoint");
        }
    }
}
