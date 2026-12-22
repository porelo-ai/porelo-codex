package org.fuin.porelo.agent.impl.codex;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.fuin.porelo.agent.api.AgentEnd;
import org.fuin.porelo.contracts.base.Json;
import org.jspecify.annotations.Nullable;

/** Reads whether a Codex turn ended and which source reported its failure. */
final class CodexRunEnd {
    private static final Pattern STATUS = Pattern.compile("^unexpected status ([45][0-9]{2})\\b");

    private CodexRunEnd() {}

    static @Nullable AgentEnd ended(String line) {
        final Map<?, ?> event = event(line);
        if (event == null) {
            return null;
        }
        if ("turn.completed".equals(event.get("type"))) {
            return new AgentEnd(true, "", AgentEnd.AGENT, null);
        }
        if (!"turn.failed".equals(event.get("type"))) {
            return null;
        }
        final String message =
                event.get("error") instanceof Map<?, ?> error
                        ? CodexJsonFormatter.text(error, "message", "Codex turn failed")
                        : "Codex turn failed";
        final Integer status = status(message);
        return new AgentEnd(
                false,
                CodexJsonFormatter.printable(message),
                status == null ? AgentEnd.AGENT : AgentEnd.PROVIDER,
                status);
    }

    private static @Nullable Integer status(String message) {
        final Matcher match = STATUS.matcher(message);
        if (match.find()) {
            return Integer.valueOf(match.group(1));
        }
        final Map<?, ?> detail = event(message);
        if (detail != null && detail.get("status") instanceof Number number) {
            final int status = number.intValue();
            if (status >= 400 && status <= 599) {
                return status;
            }
        }
        return null;
    }

    static @Nullable Map<?, ?> event(String line) {
        if (!line.stripLeading().startsWith("{")) {
            return null;
        }
        try {
            final Object value = Json.parse(line);
            return value instanceof Map<?, ?> map ? map : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
