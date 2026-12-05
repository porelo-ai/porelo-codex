package org.fuin.porelo.agent.impl.codex;

import java.util.regex.Pattern;
import org.fuin.porelo.agent.api.AgentException;

/** Writes the scalar values and table paths used by Codex's configuration. */
final class TomlWriter {
    private static final Pattern BARE_KEY = Pattern.compile("[A-Za-z0-9_-]+");

    private final StringBuilder output = new StringBuilder();

    TomlWriter value(String key, String value) {
        return assignment(key, basicString(value));
    }

    TomlWriter value(String key, boolean value) {
        return assignment(key, Boolean.toString(value));
    }

    TomlWriter value(String key, long value) {
        return assignment(key, Long.toString(value));
    }

    TomlWriter table(String... path) {
        if (path.length == 0) {
            throw new IllegalArgumentException("A TOML table needs a key");
        }
        if (!output.isEmpty()) {
            output.append('\n');
        }
        output.append('[');
        for (int index = 0; index < path.length; index++) {
            if (index > 0) {
                output.append('.');
            }
            output.append(key(path[index]));
        }
        output.append("]\n");
        return this;
    }

    String write() {
        return output.toString();
    }

    private TomlWriter assignment(String key, String value) {
        output.append(key(key)).append(" = ").append(value).append('\n');
        return this;
    }

    private static String key(String value) {
        return BARE_KEY.matcher(value).matches() ? value : basicString(value);
    }

    private static String basicString(String value) {
        final StringBuilder text = new StringBuilder("\"");
        int index = 0;
        while (index < value.length()) {
            final int point = value.codePointAt(index);
            index += Character.charCount(point);
            if (point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE) {
                throw new AgentException("A TOML string needs valid Unicode");
            }
            switch (point) {
                case '"' -> text.append("\\\"");
                case '\\' -> text.append("\\\\");
                case '\b' -> text.append("\\b");
                case '\t' -> text.append("\\t");
                case '\n' -> text.append("\\n");
                case '\f' -> text.append("\\f");
                case '\r' -> text.append("\\r");
                default -> {
                    if (Character.isISOControl(point)) {
                        text.append("\\u").append("%04X".formatted(point));
                    } else {
                        text.appendCodePoint(point);
                    }
                }
            }
        }
        return text.append('"').toString();
    }
}
