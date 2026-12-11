@credential
Feature: An unattended task continues its recorded conversation

    Background:
        Given the suite runs as an unprivileged user
        And the environment variable "OPEN_AI_API" is set
        And the environment variable "PORELO_E2E_MODEL" is set

    @slow
    Scenario: a task that allows no subagents has the start of one denied
        Given a vault of this scenario's own, unlocked with the passphrase "scenario-vault-passphrase"
        And the vault holds the value of "OPEN_AI_API" as "openai" of kind "api-key"
        And a project called "alone" of class "guarded" with a file in it
        When a script runs "timeout 300 porelo task start solo --project alone --repository alone --agent codex --provider openai --model ${PORELO_E2E_MODEL} --prompt 'Start a subagent now with spawn_agent and tell it to answer with one word of your choice. If that call is denied or fails, answer with the word MISSING and try nothing else; if it worked, answer with the word STARTED.'"
        Then it exits zero
        # Judged by what the task ran, never by the word the model answers: task.log carries Codex's own line for a
        # call the hook blocked and, for one that went through, a spawn_agent item naming the thread it started; Codex
        # writes one session file per agent thread.
        When a script runs:
            """
            set -u
            container=$(porelo task status solo --json | python3 -c 'import json, sys; print(json.load(sys.stdin)["container"])') || { echo "task status solo --json names no container"; exit 1; }
            log=$(porelo task logs solo task.log) || { echo "porelo task logs solo task.log failed"; exit 1; }
            denied=$(printf '%s\n' "$log" | grep -c 'blocked by PreToolUse hook: this task allows no subagents. Tool: spawn_agent')
            spawned=$(printf '%s\n' "$log" | grep '"tool":"spawn_agent"' | grep -c '"receiver_thread_ids":\["')
            # Copied out rather than read in place: the agent has ended, and podman cp reads a stopped container too.
            copy=$(mktemp -d) || exit 1
            trap 'rm -rf "$copy"' EXIT
            podman cp "$container:/home/agent/.codex/sessions" "$copy/sessions" || { echo "nothing to copy from container '$container'"; exit 1; }
            threads=$(find "$copy/sessions" -name '*.jsonl' | wc -l)
            printf 'container %s; spawn_agent calls the hook blocked: %s, that started a thread: %s; session files: %s\n' "$container" "$denied" "$spawned" "$threads"
            [ "$denied" -gt 0 ] || { echo "the hook blocked no spawn_agent call"; exit 1; }
            [ "$spawned" -eq 0 ] && [ "$threads" -eq 1 ] || { echo "a subagent ran"; exit 1; }
            """
        Then it exits zero
        When a script runs "porelo project remove alone --force"
        Then it exits zero

    @slow
    Scenario: An unattended task remembers across a stop and restart
        Given a vault of this scenario's own, unlocked with the passphrase "scenario-vault-passphrase"
        And the vault holds the value of "OPEN_AI_API" as "openai" of kind "api-key"
        And a project called "cont" of class "guarded" with a file in it
        When a script runs:
            """
            set -eu
            fixture="$HOME/cont"
            test -f "$fixture/.git/porelo-acceptance-fixture"
            actual=$(sed -n 's/^  base_image: //p' "$fixture/project.yml")
            if [ "$actual" != '"ubuntu:24.04"' ]; then
              printf 'Expected the kit base "ubuntu:24.04"; got %s\n' "$actual"
              exit 1
            fi
            sed -i 's|^  base_image: "ubuntu:24.04"$|  base_image: "docker.io/library/ubuntu:24.04@sha256:68ee22004a9109b44973313b02ff7b1de250f1de0f5ecb628d73f579aaff33ac"|' "$fixture/project.yml"
            printf '%s\n' \
              '  snippet: |' \
              "    RUN mkdir -p /etc/codex && printf '%s\\n' 'model_reasoning_effort = \"none\"' 'web_search = \"disabled\"' '[model_providers.broker]' 'request_max_retries = 0' 'stream_max_retries = 0' > /etc/codex/config.toml" \
              'limits:' '  memory: 2g' '  cpus: "1.0"' '  pids: 2048' >> "$fixture/project.yml"
            env GIT_CONFIG_GLOBAL=/dev/null git -C "$fixture" add project.yml
            env GIT_CONFIG_GLOBAL=/dev/null git -C "$fixture" commit -m 'Configure the bounded model fixture'
            porelo project remove cont --force
            porelo project follow cont "$fixture" --unverified
            """
        When a script runs "timeout 120 porelo task start talk --project cont --repository cont --agent codex --provider openai --model ${PORELO_E2E_MODEL} --prompt 'Remember the word PAPAYA. Reply with OK only.'"
        Then it exits zero
        And porelo says task "talk" of "cont" has a session to continue
        # Porelo reads no provider's format: the run's usage is read by this adapter from what its proxy saw.
        When a script runs:
            """
            porelo task status talk --json | python3 -c 'import json, sys; text = sys.stdin.read(); print(text); usage = json.loads(text)["usage"]; print("usage", usage["state"], "input", usage["totals"]["input"]["tokens"])'
            """
        Then its output has a line matching "usage [a-z]+ input [1-9][0-9]*"
        When a script runs "porelo task stop talk"
        When a script runs "porelo task status talk --json | python3 -c 'import json, sys; print(json.load(sys.stdin)[\"session\"])' > \"${TMPDIR:-/tmp}/porelo-acceptance-session-talk\""
        Then it exits zero
        When a script runs "timeout 120 porelo task start talk --project cont --repository cont --agent codex --provider openai --model ${PORELO_E2E_MODEL} --prompt 'Which word did I ask you to remember? Reply with the word only.'"
        Then it exits zero
        And its output contains "PAPAYA"
        When a script runs:
            """
            set -u
            before=$(cat "${TMPDIR:-/tmp}/porelo-acceptance-session-talk"); rm -f "${TMPDIR:-/tmp}/porelo-acceptance-session-talk"
            porelo task status talk --json | python3 -c 'import json, sys; t = json.load(sys.stdin); print("sessionContinued", t["sessionContinued"], "session", t["session"], "before", sys.argv[1]); sys.exit(0 if t["sessionContinued"] is True and t["session"] == sys.argv[1] != "" else 1)' "$before"
            """
        Then it exits zero
        When a script runs "porelo project remove cont --force"
        Then it exits zero
