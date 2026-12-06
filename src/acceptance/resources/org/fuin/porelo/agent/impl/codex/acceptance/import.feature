@credential
Feature: An imported ChatGPT sign-in is kept as the provider's record and never renewed

    Porelo copies the ChatGPT sign-in Codex keeps after its own login into the vault, as a record at the ChatGPT
    instance, with the account id a call carries. The copy shares its refresh token with the sign-in Codex still uses,
    so Porelo keeps neither that token nor the renewal client: a rotated refresh token would end the person's session
    in Codex. Stand-in values only; no real provider is reached with them.

    Background:
        Given the suite runs as an unprivileged user

    @slow
    Scenario: an imported ChatGPT sign-in is kept without what renews it, and a task never holds it
        # A refresh token kept by Porelo would let a renewal end the person's own Codex session, and a copied token
        # inside a task could be spent or stolen there.
        Given a vault of this scenario's own, unlocked with the passphrase "scenario-vault-passphrase"
        And a project called "imported" of class "guarded" with a file in it
        When a script runs:
            """
            dir="$PORELO_VAULT.codex-import"
            mkdir -p "$dir"
            # The access token is a stand-in JWT that ends in 2100; the import reads its end from the token itself.
            cat > "$dir/auth.json" <<'JSON'
            {"auth_mode": "chatgpt", "tokens": {"access_token": "eyJhbGciOiAibm9uZSJ9.eyJleHAiOiA0MTAyNDQ0ODAwLCAibm90ZSI6ICJzdGFuZC1pbi1hY2Nlc3MtdG9rZW4ifQ.c3RhbmQtaW4",
             "refresh_token": "stand-in-refresh-token", "account_id": "stand-in-account-token"}}
            JSON
            chmod 600 "$dir/auth.json"
            porelo vault import codex --config-dir "$dir" --provider chatgpt; echo "exit $?"
            rm -r "$dir"
            porelo credentials list --json | python3 -c 'import json, sys; text = sys.stdin.read(); print(text); [print("record", e["name"], e["type"], e.get("for", {}).get("adapter", "-")) for e in json.loads(text)]'
            """
        Then its output contains "exit 0"
        And its output has a line matching "imported +chatgpt \(oauth, [0-9]+ characters\).*"
        And its output contains "is not renewed and ends when its token does"
        And its output has a line matching "record chatgpt-oauth oauth chatgpt"
        And its output does not contain "c3RhbmQtaW4"
        And its output does not contain "stand-in-refresh-token"
        And its output does not contain "auth.openai.com"
        And its output does not contain "app_EMoamEEZ73f0CkXaXp7hrann"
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
