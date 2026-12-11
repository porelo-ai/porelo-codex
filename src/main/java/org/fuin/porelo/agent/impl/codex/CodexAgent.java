package org.fuin.porelo.agent.impl.codex;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.fuin.porelo.agent.api.AgentContracts;
import org.fuin.porelo.agent.api.AgentEnd;
import org.fuin.porelo.agent.api.AgentException;
import org.fuin.porelo.agent.api.AgentMain;
import org.fuin.porelo.agent.api.AnswerUsage;
import org.fuin.porelo.agent.api.ContainerSetup;
import org.fuin.porelo.agent.api.CredentialExtractor;
import org.fuin.porelo.agent.api.Finder;
import org.fuin.porelo.agent.api.HeadlessFlags;
import org.fuin.porelo.agent.api.ImageLayer;
import org.fuin.porelo.agent.api.LogFormatter;
import org.fuin.porelo.agent.api.RunRequest;
import org.fuin.porelo.agent.api.ToolEvent;
import org.fuin.porelo.agent.api.YamlAgent;
import org.fuin.porelo.agent.wire.UsageReaders;
import org.fuin.porelo.wire.LimitFactors;
import org.fuin.porelo.wire.adapter.AdapterDescription;
import org.jspecify.annotations.Nullable;

/**
 * Codex CLI's definition and agent protocol entry point.
 *
 * <p>The image layer and headless flags are answered from {@code codex.yaml}. The describe names
 * every function this class answers, since Porelo calls no other.
 */
public final class CodexAgent extends YamlAgent {

    private final LimitFactors limits;

    /** Loads the packaged Codex definition, every time limit at its default. */
    public CodexAgent() {
        this(LimitFactors.DEFAULT);
    }

    private CodexAgent(LimitFactors limits) {
        super("codex", UsageReaders.declaration());
        this.limits = limits;
    }

    /** {@inheritDoc} */
    @Override
    public CodexAgent withLimits(LimitFactors limits) {
        return new CodexAgent(limits);
    }

    /** {@inheritDoc} */
    @Override
    public AdapterDescription describe() {
        return AdapterDescription.of(
                "codex",
                List.of(),
                AdapterDescription.Service.of(
                        AgentContracts.AGENT,
                        List.of(CodexCredentialExtractor.OAUTH, "api-key"),
                        "definition",
                        "build-command",
                        "extract-credential",
                        "find",
                        "container-setup",
                        "format-log",
                        "ended",
                        "tool-events",
                        "image-layer",
                        "headless",
                        "read-usage"));
    }

    /** {@inheritDoc} */
    @Override
    public CredentialExtractor credentialExtractor() {
        return new CodexCredentialExtractor();
    }

    /**
     * Returns what Codex CLI finds of itself.
     *
     * @return Finder reading Codex CLI's own files.
     */
    @Override
    public Finder finder() {
        return new CodexFindings();
    }

    /** {@inheritDoc} */
    @Override
    public ContainerSetup containerSetup() {
        return new CodexContainerSetup(limits);
    }

    /** {@inheritDoc} */
    @Override
    public List<String> headlessCommand(RunRequest request) {
        if (request.maxTurns() != null) {
            throw new AgentException("Codex CLI does not support a turn limit");
        }
        final List<String> command = new ArrayList<>(definition().sandboxedCommand());
        command.add("exec");
        if (request.resumeSession() != null) {
            command.add("resume");
        }
        if (request.model() != null) {
            command.add("--model");
            command.add(request.model());
        }
        if (request.machineReadable()) {
            command.add("--json");
        }
        command.add("--");
        if (request.resumeSession() != null) {
            command.add(request.resumeSession());
        }
        command.add(request.prompt());
        return List.copyOf(command);
    }

    /** {@inheritDoc} */
    @Override
    public LogFormatter logFormatter() {
        return new CodexJsonFormatter();
    }

    /** {@inheritDoc} */
    @Override
    public @Nullable AgentEnd ended(String line) {
        return CodexRunEnd.ended(line);
    }

    /** {@inheritDoc} */
    @Override
    public List<ToolEvent> toolEvents(String line) {
        return CodexToolEvents.read(line);
    }

    /** {@inheritDoc} */
    @Override
    public @Nullable AnswerUsage readUsage(
            String target,
            String request,
            boolean stream,
            List<String> events,
            int status,
            Map<String, String> headers) {
        return UsageReaders.read(target, request, stream, events, status, headers);
    }

    /** {@inheritDoc} */
    @Override
    public ImageLayer imageLayer() {
        return definition().imageLayer();
    }

    /** {@inheritDoc} */
    @Override
    public HeadlessFlags headless() {
        return definition().headless();
    }

    /**
     * Serves the published agent protocol.
     *
     * @param args Protocol mode and its arguments.
     */
    public static void main(String[] args) {
        AgentMain.run(new CodexAgent(), args);
    }
}
