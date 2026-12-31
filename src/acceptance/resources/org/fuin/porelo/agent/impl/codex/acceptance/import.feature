@credential
Feature: A ChatGPT sign-in is not taken over from Codex

    A copy of the ChatGPT sign-in Codex holds shares its refresh token with Codex's own session, so it could not be
    renewed and would end by itself. Porelo refuses it and names its own sign-in. Stand-in values only; no real
    provider is reached with them.

    Background:
        Given the suite runs as an unprivileged user

    @slow
    Scenario: a ChatGPT sign-in is not taken over, and a task never holds one stored by a sign-in
        # A copy would end in the middle of work, and a token inside a task could be spent or stolen there.
        Given a vault of this scenario's own, unlocked with the passphrase "scenario-vault-passphrase"
        And a project called "imported" of class "guarded" with a file in it
        When a script runs:
            """
            dir="$PORELO_VAULT.codex-import"
            mkdir -p "$dir"
            # The access token is a stand-in JWT that ends in 2100; its end is read from the token itself.
            cat > "$dir/auth.json" <<'JSON'
            {"auth_mode": "chatgpt", "tokens": {"access_token": "eyJhbGciOiAibm9uZSJ9.eyJleHAiOiA0MTAyNDQ0ODAwLCAibm90ZSI6ICJzdGFuZC1pbi1hY2Nlc3MtdG9rZW4ifQ.c3RhbmQtaW4",
             "refresh_token": "stand-in-refresh-token", "account_id": "stand-in-account-token"}}
            JSON
            chmod 600 "$dir/auth.json"
            before=$(porelo credentials list --json) || exit 1
            code=0; said=$(porelo vault import codex --config-dir "$dir" --provider chatgpt 2>&1) || code=$?
            # Joined to one line, so a fold in the refusal does not matter.
            echo "import exit $code: $(printf %s "$said" | tr -s '[:space:]' ' ')"
            after=$(porelo credentials list --json) || exit 1
            [ "$after" = "$before" ] && echo "the import stored nothing" || echo "the import stored a record"
            """
        Then its output has a line matching "import exit [1-9][0-9]*: .*"
        And its output contains "the import stored nothing"
        And its output contains "cannot be renewed"
        And its output contains "porelo vault login codex"
        And its output does not contain "--force"
        And its output does not contain "c3RhbmQtaW4"
        And its output does not contain "stand-in-refresh-token"
        And its output does not contain "auth.openai.com"
        And its output does not contain "app_EMoamEEZ73f0CkXaXp7hrann"
        # Nothing listens at the token URL, so no renewal can reach OpenAI with a stand-in.
        When a script runs:
            """
            dir="$PORELO_VAULT.codex-import"
            porelo vault login codex --credentials-from "$dir" --token-url http://127.0.0.1:9/token; echo "login exit $?"
            rm -r "$dir"
            porelo credentials list --json | python3 -c 'import json, sys; text = sys.stdin.read(); print(text); [print("record", e["name"], e["type"], e.get("for", {}).get("adapter", "-")) for e in json.loads(text)]'
            """
        Then its output contains "login exit 0"
        And its output has a line matching "record chatgpt-oauth oauth chatgpt"
        And its output does not contain "c3RhbmQtaW4"
        And its output does not contain "stand-in-refresh-token"
        When a task is started in "imported" for the "codex" agent through "chatgpt" and left running
        # The stand-in is refused upstream; what counts is that the broker lent the record and the task never saw it.
        And the task's container runs:
            """
            timeout 120 codex exec --skip-git-repo-check "Reply with exactly the word PORELOLIVE and nothing else." >/dev/null 2>&1
            env | grep -q -e 'stand-in-refresh-token' -e 'eyJleHAiOiA0MTAyNDQ0ODAwLCAibm90ZSI6ICJzdGFuZC1pbi1hY2Nlc3MtdG9rZW4ifQ'; environment=$?
            grep -rq -e 'stand-in-refresh-token' -e 'eyJleHAiOiA0MTAyNDQ0ODAwLCAibm90ZSI6ICJzdGFuZC1pbi1hY2Nlc3MtdG9rZW4ifQ' "$HOME"; home=$?
            case "$environment $home" in "1 1") echo "no stand-in in the task" ;; 0*|*0) echo "a stand-in is in the task" ;; *) echo "the task could not be searched: environment $environment, home $home" ;; esac
            """
        Then its output contains "no stand-in in the task"
        And the task's broker saw a request
        When a script runs "porelo project remove imported --force"
        Then it exits zero
