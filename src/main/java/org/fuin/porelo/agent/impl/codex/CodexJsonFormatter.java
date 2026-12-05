package org.fuin.porelo.agent.impl.codex;

import static java.util.Objects.requireNonNullElse;

import java.util.Map;
import org.fuin.porelo.agent.api.AgentEnd;
import org.fuin.porelo.agent.api.LogFormatter;
import org.fuin.porelo.agent.support.LogText;
import org.fuin.porelo.agent.support.LogText.TrueText;
import org.jspecify.annotations.Nullable;

/**
 * Reads Codex's JSONL output without treating a failed turn as an answered prompt. A person reads
 * what the agent says and does: an event that reports an error is always shown, as such; any other
 * event this class does not word is left out rather than shown as it came; a line that is not JSON
 * still shows as it came.
 */
public final class CodexJsonFormatter implements LogFormatter {

    /** {@inheritDoc} */
    @Override
    public @Nullable String format(String line) {
        final Map<?, ?> event = CodexRunEnd.event(line);
        if (event == null) {
            return printable(line);
        }
        final Object type = event.get("type");
        if ("thread.started".equals(type) || "turn.started".equals(type)) {
            return trouble(event);
        }
        final AgentEnd end = CodexRunEnd.ended(line);
        if (end != null) {
            return end.finished() ? "-- done" : "-- error: " + end.error();
        }
        if ("item.completed".equals(type) && event.get("item") instanceof Map<?, ?> item) {
            if ("agent_message".equals(item.get("type"))
                    && item.get("text") instanceof String text) {
                return printable(text);
            }
            final String tool = tool(item);
            if (tool != null) {
                return tool;
            }
        }
        if (event.get("item") instanceof Map<?, ?> item) {
            final String trouble = trouble(item);
            if (trouble != null) {
                return trouble;
            }
        }
        return trouble(event);
    }

    /**
     * A tool Codex used, on one line with what it was used on and whether it failed, or {@code
     * null} for an item that is no tool this class words. Never its output or what it wrote.
     */
    private static @Nullable String tool(Map<?, ?> item) {
        final String used =
                switch (String.valueOf(item.get("type"))) {
                    case "command_execution" -> command(item);
                    case "file_change" -> "[edit] " + paths(item.get("changes"));
                    case "mcp_tool_call" ->
                            "[mcp] "
                                    + label(text(item, "server", "?"))
                                    + "/"
                                    + label(text(item, "tool", "?"));
                    case "web_search" ->
                            "[search] " + LogText.cut(LogText.oneLine(text(item, "query", "")));
                    case "todo_list" ->
                            item.get("items") instanceof java.util.List<?> items
                                    ? "[todo] " + count(items.size(), "item")
                                    : null;
                    default -> null;
                };
        if (used == null) {
            return null;
        }
        if (!failed(item)) {
            return visible(used);
        }
        final String reason = reason(item);
        return visible(used + " failed" + (reason == null ? "" : ": " + reason));
    }

    /** A command by its first line, a sign that it has more, and its exit code when it has one. */
    private static String command(Map<?, ?> item) {
        final String command = text(item, "command", "");
        final String first = requireNonNullElse(LogText.firstLine(command), command.strip());
        return "[command] "
                + LogText.cut(LogText.oneLine(first))
                // Split as LogText.firstLine splits, so a Unicode line break is counted too.
                + (command.strip().split("\\R").length > 1 ? " …" : "")
                + (item.get("exit_code") instanceof Number exit
                        ? " (exit " + number(exit) + ")"
                        : "");
    }

    /** The first path a file change names, and how many more it names. */
    private static String paths(@Nullable Object changes) {
        final java.util.List<String> paths = new java.util.ArrayList<>();
        if (changes instanceof java.util.List<?> list) {
            for (final Object change : list) {
                if (change instanceof Map<?, ?> map
                        && nonBlank(map.get("path")) instanceof String p) {
                    paths.add(p);
                }
            }
        }
        if (paths.isEmpty()) {
            return "a file";
        }
        return LogText.cut(LogText.oneLine(paths.getFirst()))
                + (paths.size() > 1 ? " and " + (paths.size() - 1) + " more" : "");
    }

    /**
     * Whether a tool's item says it failed: a status of failure, a command's non-zero exit, an
     * error mark, or an error it carries.
     */
    private static boolean failed(Map<?, ?> item) {
        return failure(item.get("status"))
                || item.get("exit_code") instanceof Number exit && exit.doubleValue() != 0
                || LogText.marked(item.get("is_error"), TrueText.EXACT)
                || LogText.marked(item.get("isError"), TrueText.EXACT)
                || carries(item.get("error"));
    }

    /** How many lines that are not blank a failure's reason shows, so its cause is among them. */
    private static final int REASON_LINES = 3;

    /**
     * Why a tool failed: the first lines of its error, else of a command's output, joined on one
     * line and cut; {@code null} when it gives none.
     */
    private static @Nullable String reason(Map<?, ?> item) {
        final Object error = item.get("error");
        final String said;
        if (nonBlank(error) instanceof String own) {
            said = own;
        } else if (error instanceof Map<?, ?> nested
                && nonBlank(nested.get("message")) instanceof String message) {
            said = message;
        } else if (nonBlank(item.get("aggregated_output")) instanceof String output) {
            said = output;
        } else {
            return null;
        }
        return LogText.cut(
                LogText.oneLine(
                        String.join(
                                " | ",
                                said.lines()
                                        .filter(line -> !line.isBlank())
                                        .limit(REASON_LINES)
                                        .map(String::strip)
                                        .toList())));
    }

    /**
     * A name between a mark's brackets, on one line, cut, and without brackets of its own, so it
     * cannot close the mark and open another.
     */
    private static String label(String name) {
        return LogText.cut(LogText.oneLine(name.replaceAll("[\\[\\]]", " ")));
    }

    private static String count(long n, String thing) {
        return n + " " + thing + (n == 1 ? "" : "s");
    }

    private static String number(Number value) {
        return value.doubleValue() == Math.floor(value.doubleValue())
                ? String.valueOf(value.longValue())
                : String.valueOf(value);
    }

    /** The words a status uses for a step that went wrong. */
    private static final java.util.Set<String> FAILED =
            java.util.Set.of(
                    "failed",
                    "failure",
                    "error",
                    "killed",
                    "rejected",
                    "denied",
                    "aborted",
                    "declined",
                    "cancelled",
                    "canceled");

    /**
     * Words for a reported error or warning, or {@code null}, so an event that says nothing stays
     * out. An error is named by the event's type, its level, a status of failure, an error mark, or
     * an error it carries; a warning by its type or level.
     */
    private static @Nullable String trouble(Map<?, ?> event) {
        final boolean error =
                names(event.get("type"), "error", "fail", "fatal", "exception")
                        || names(event.get("level"), "error", "fatal")
                        || failure(event.get("status"))
                        || LogText.marked(event.get("is_error"), TrueText.EXACT)
                        || LogText.marked(event.get("isError"), TrueText.EXACT)
                        || carries(event.get("error"));
        final boolean warning =
                names(event.get("type"), "warn") || names(event.get("level"), "warn");
        if (!error && !warning) {
            return null;
        }
        return printable((error ? "[error] " : "[warning] ") + LogText.oneLine(troubleText(event)));
    }

    private static boolean names(@Nullable Object value, String... words) {
        if (!(value instanceof String text)) {
            return false;
        }
        final String lower = text.toLowerCase(java.util.Locale.ROOT);
        for (final String word : words) {
            if (lower.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static boolean failure(@Nullable Object status) {
        return status instanceof String text
                && FAILED.contains(text.strip().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * Whether a field holds an error: any text, a flag that is set, a number, a list or an object.
     */
    private static boolean carries(@Nullable Object error) {
        return nonBlank(error) != null
                || Boolean.TRUE.equals(error)
                || error instanceof Number
                || error instanceof java.util.List<?> list && !list.isEmpty()
                || error instanceof Map<?, ?> map && !map.isEmpty();
    }

    /**
     * What an error says: its own text or message, the event's message, the error, or what it is.
     */
    private static String troubleText(Map<?, ?> event) {
        final Object error = event.get("error");
        final String own = nonBlank(error);
        if (own != null) {
            return own;
        }
        if (error instanceof Map<?, ?> nested
                && nonBlank(nested.get("message")) instanceof String m) {
            return m;
        }
        final String message = nonBlank(event.get("message"));
        if (message != null) {
            return message;
        }
        if (error != null && !Boolean.TRUE.equals(error)) {
            return String.valueOf(error);
        }
        return String.valueOf(event.get("type"));
    }

    private static @Nullable String nonBlank(@Nullable Object value) {
        return value instanceof String text && !text.isBlank() ? text.strip() : null;
    }

    static String text(Map<?, ?> map, String key, String fallback) {
        return map.get(key) instanceof String value && !value.isBlank() ? value : fallback;
    }

    /** Drops the control characters but the line break and the tab, cutting nothing. */
    private static String visible(String text) {
        final StringBuilder clean = new StringBuilder();
        text.codePoints()
                .filter(value -> !Character.isISOControl(value) || value == '\n' || value == '\t')
                .forEach(clean::appendCodePoint);
        return clean.toString();
    }

    static String printable(String text) {
        final StringBuilder clean = new StringBuilder();
        text.codePoints()
                .filter(value -> !Character.isISOControl(value) || value == '\n' || value == '\t')
                .limit(LogText.LIMIT)
                .forEach(clean::appendCodePoint);
        return clean.toString();
    }
}
