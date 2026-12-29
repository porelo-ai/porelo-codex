@credential
Feature: A mailbox message wakes the composer without interrupting work

    Background:
        Given the suite runs as an unprivileged user
        And the environment variable "OPEN_AI_API" is set
        And the environment variable "PORELO_E2E_MODEL" is set

    @slow
    Scenario: A message to an idle task obtains a computed answer
        Given a vault of this scenario's own, unlocked with the passphrase "scenario-vault-passphrase"
        And the vault holds the value of "OPEN_AI_API" as "openai" of kind "api-key"
        And a daemon of this scenario's own
        And a project called "wake" of class "guarded" with a file in it
        When a script runs:
            """
            set -eu
            fixture="$HOME/wake"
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
            porelo project remove wake --force
            porelo project follow wake "$fixture" --unverified
            """
        And a terminal on the machine
        When I run "porelo task start wake --project wake --repository wake --agent codex --provider openai --model ${PORELO_E2E_MODEL} --clearance deny"
        Then the "codex" agent in task "wake" of "wake" reaches work without being asked anything
        # Codex takes a line from outside only once its session had a turn.
        When I type "Reply with the single word PONG."
        And I press Enter
        Then within 120 seconds this script exits zero:
            """
            container=$(porelo task status wake --json | python3 -c 'import json, sys; print(json.load(sys.stdin)["container"])') || { echo "task status wake --json names no container"; exit 1; }
            screen=$(podman exec --user root "$container" tmux -S /run/porelo-tmux/tmux capture-pane -p -t porelo)
            printf '%s\n' "$screen" | grep -v 'single word PONG' | grep -qw PONG && ! printf '%s\n' "$screen" | grep -qF 'esc to interrupt' && exit 0
            printf 'screen, last lines:\n'; printf '%s\n' "$screen" | grep -v '^ *$' | tail -12
            exit 1
            """
        # What a person has half written stands in the input while the message comes.
        When I type "half a request, never sent"
        When a script runs "echo 'What is 1234 plus 4321? Reply with the digits only.' | porelo talk tell wake"
        Then it exits zero
        # A note from the person is answered in the agent's own output, never with a message, as its card says: the
        # answer is read from the task's screen, where one sent only as a message to the person never shows.
        And within 120 seconds this script exits zero:
            """
            container=$(porelo task status wake --json | python3 -c 'import json, sys; print(json.load(sys.stdin)["container"])') || { echo "task status wake --json names no container"; exit 1; }
            screen=$(podman exec --user root "$container" tmux -S /run/porelo-tmux/tmux capture-pane -p -S - -t porelo) || { echo "the task's screen could not be read"; exit 1; }
            printf '%s\n' "$screen" | grep -qE '5,?555' && exit 0
            printf 'screen:\n%s\n' "$screen"; exit 1
            """
        # The half-written request still stands in the input, once and unsent: a line typed into the console would
        # have joined it and sent both.
        Then within 30 seconds this script exits zero:
            """
            container=$(porelo task status wake --json | python3 -c 'import json, sys; print(json.load(sys.stdin)["container"])') || { echo "task status wake --json names no container"; exit 1; }
            screen=$(podman exec --user root "$container" tmux -S /run/porelo-tmux/tmux capture-pane -p -S - -t porelo) || { echo "the task's screen could not be read"; exit 1; }
            [ "$(printf '%s\n' "$screen" | grep -cF 'half a request, never sent')" -eq 1 ] &&
              [ "$(printf '%s\n' "$screen" | grep -v '^ *$' | grep -F -B 1 -A 1 'half a request, never sent' | grep -cF '────')" -eq 2 ] && exit 0
            printf 'screen, last lines:\n'; printf '%s\n' "$screen" | grep -v '^ *$' | tail -25
            exit 1
            """
        When a script runs "porelo task remove wake --force"
        And a script runs "porelo project remove wake --force"
        Then it exits zero

    @slow
    Scenario: A message arriving during work is handled after the turn
        Given a vault of this scenario's own, unlocked with the passphrase "scenario-vault-passphrase"
        And the vault holds the value of "OPEN_AI_API" as "openai" of kind "api-key"
        And a daemon of this scenario's own
        And a project called "busy" of class "guarded" with a file in it
        When a script runs:
            """
            set -eu
            fixture="$HOME/busy"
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
            porelo project remove busy --force
            porelo project follow busy "$fixture" --unverified
            """
        And a terminal on the machine
        When I run "porelo task start busy --project busy --repository busy --agent codex --provider openai --model ${PORELO_E2E_MODEL} --clearance deny"
        Then the "codex" agent in task "busy" of "busy" reaches work without being asked anything
        When I type "Run the shell command 'sleep 10' with your shell tool."
        And I press Enter
        Then within 60 seconds this script exits zero:
            """
            container=$(porelo task status busy --json | python3 -c 'import json, sys; print(json.load(sys.stdin)["container"])') || { echo "task status busy --json names no container"; exit 1; }
            podman exec --user root "$container" tmux -S /run/porelo-tmux/tmux capture-pane -p -t porelo | grep -qF 'esc to interrupt'
            """
        When a script runs "echo 'What is 1234 plus 4321? Reply with the digits only.' | porelo talk tell busy"
        Then it exits zero
        # A note from the person is answered in the agent's own output, never with a message, as its card says: the
        # answer is read from the task's screen, where one sent only as a message to the person never shows.
        And within 120 seconds this script exits zero:
            """
            container=$(porelo task status busy --json | python3 -c 'import json, sys; print(json.load(sys.stdin)["container"])') || { echo "task status busy --json names no container"; exit 1; }
            screen=$(podman exec --user root "$container" tmux -S /run/porelo-tmux/tmux capture-pane -p -S - -t porelo) || { echo "the task's screen could not be read"; exit 1; }
            printf '%s\n' "$screen" | grep -qE '5,?555' && exit 0
            printf 'screen:\n%s\n' "$screen"; exit 1
            """
        When a script runs "porelo task remove busy --force"
        And a script runs "porelo project remove busy --force"
        Then it exits zero
