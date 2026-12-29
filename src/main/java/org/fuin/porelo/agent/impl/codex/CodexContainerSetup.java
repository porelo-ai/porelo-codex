package org.fuin.porelo.agent.impl.codex;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.fuin.porelo.agent.api.AgentException;
import org.fuin.porelo.agent.api.ContainerFile;
import org.fuin.porelo.agent.api.ContainerSetup;
import org.fuin.porelo.agent.api.McpServer;
import org.fuin.porelo.agent.api.SetupContext;
import org.fuin.porelo.agent.support.ContainerSetupChecks;
import org.fuin.porelo.contracts.base.Json;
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
 * passed. If a pin changes the hash or the tool's name, the hook silently does not run or does not
 * match; the scenario in {@code session.feature} sees that, by the threads that ran.
 *
 * <p><strong>Skills are hidden, not off.</strong> Measured on 0.163.0: {@code include_instructions}
 * false leaves them out of the agent's instructions; a skill's file can still be read through the
 * shell.
 */
public final class CodexContainerSetup implements ContainerSetup {
    private static final ContainerSetupChecks CHECKS = new ContainerSetupChecks("Codex");

    static final String CONFIG = "/home/agent/.codex/config.toml";
    static final String HOOKS = "/home/agent/.codex/hooks.json";

    /**
     * A regular expression over the tool's name, which Codex has handed the hook both as {@code
     * spawn_agent} (measured on 0.163.0 in a task) and as namespace and name joined.
     */
    private static final String MATCHER = "(collaboration)?spawn_agent";

    /** Inline, since a {@link ContainerFile} carries no executable bit. */
    private static final String DENY =
            "cat >/dev/null; printf '%s' '{\"hookSpecificOutput\":{\"hookEventName\":\"PreToolUse\","
                    + "\"permissionDecision\":\"deny\","
                    + "\"permissionDecisionReason\":\"this task allows no subagents\"}}'";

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
        timeoutSeconds = ContainerSetupChecks.hookTimeoutSeconds(limits);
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

    private static TomlWriter mcpServers(TomlWriter toml, List<McpServer> servers) {
        for (final McpServer server : servers) {
            toml.table("mcp_servers", server.name())
                    .value("url", server.address())
                    .table("mcp_servers", server.name(), "http_headers")
                    .value("Authorization", "Bearer " + server.token());
        }
        return toml;
    }

    private List<ContainerFile> withHook(int subagents, ContainerFile config) {
        final ContainerFile wake = ContainerFile.of(CodexWake.COMMAND, CodexWake.script());
        return subagents > 0
                ? List.of(config, wake)
                : List.of(config, wake, ContainerFile.of(HOOKS, hooksFile()));
    }

    /** {@inheritDoc} */
    @Override
    public List<ContainerFile> files(SetupContext context) {
        // A line typed in one burst with Enter right after it, as an older Porelo wakes and as the
        // acceptance suite types. Measured on 0.174.0: without this it stands unsent in the input
        // box until a second Enter.
        final TomlWriter toml = new TomlWriter().value("disable_paste_burst", true);
        final List<McpServer> servers = CHECKS.mcpServers(context.mcpServers());
        if (context.endpoint().isEmpty() && context.token().isEmpty()) {
            final String config = mcpServers(settings(toml, context.subagents()), servers).write();
            return withHook(
                    context.subagents(),
                    servers.isEmpty()
                            ? ContainerFile.of(CONFIG, config)
                            : ContainerFile.secret(CONFIG, config));
        }
        CHECKS.endpoint(context.endpoint());
        CHECKS.token(context.token());
        final String workspace = CHECKS.trustedWorkspace(context.workspace());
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
                ContainerFile.secret(
                        CONFIG, mcpServers(settings(toml, context.subagents()), servers).write()));
    }
}
