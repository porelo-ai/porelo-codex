package org.fuin.porelo.agent.impl.codex;

/**
 * The command Porelo runs in the container to hand Codex one line without typing it.
 *
 * <p>It queues the line with Codex's own command for the session a person sees. Before that
 * session's first turn Codex has nothing to queue into; the command then fails and says so.
 */
final class CodexWake {

    /**
     * The script {@code codex.yaml} names as the wake command; the setup writes it without a mode.
     */
    static final String COMMAND = "/home/agent/.codex/porelo-wake-line";

    private static final String SCRIPT =
            """
            #!/bin/sh
            # Written by Porelo. Queues one line for the session a person sees: exit 0 once Codex holds it.
            set -eu
            home=${CODEX_HOME:-$HOME/.codex}
            locks=$home/thread-writer-locks
            for lock in $(ls -t "$locks" 2>/dev/null); do
                # A running session holds the lock named after it; the file of one that crashed stays behind.
                if flock -n "$locks/$lock" true 2>/dev/null; then
                    continue
                fi
                id=${lock%.lock}
                for file in "$home"/sessions/*/*/*/rollout-*-"$id".jsonl; do
                    # Without its file yet, it may be the one a person sees: an older one must not get the line instead.
                    [ -f "$file" ] || break 2
                    # A subagent's or an unattended run's is passed over by its source.
                    if head -n 1 "$file" | grep -q '"source":"cli"'; then
                        exec codex queue --thread "$id" --message "$1"
                    fi
                done
            done
            echo "Codex has no session to take the line yet: it begins with the first input" >&2
            exit 1
            """;

    private CodexWake() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns the command's script.
     *
     * @return File content.
     */
    static String script() {
        return SCRIPT;
    }
}
