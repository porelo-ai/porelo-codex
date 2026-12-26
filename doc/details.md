# Codex CLI adapter in detail

## The package

- **The adapter is discovered through Porelo's published agent protocol.** Its package supplies the adapter
  executable and bill of materials.
- **A task image downloads the pinned Codex CLI and code-mode host archives** of the package's architecture,
  x86-64 or arm64, and verifies each digest before extraction.
- **It requires Porelo 0.5.1~snapshot.718 or newer**, the first that speaks the agent contract the adapter
  describes, Agent 8.1.

## What the agent describes

`adapter describe`, in `/usr/libexec/porelo/adapters/codex/`, answers what Porelo asks of every adapter: the
service `agent` on the contract Agent 8.1, the functions it serves and the kinds of credential it takes, `oauth` and
`api-key`. Porelo calls no function the describe leaves out, and refuses an agent describing another major of the
contract.

## The providers

- **ChatGPT is the default provider.** The adapter declares device-code login and collects its OAuth record
  for host-side vault storage, account routing and renewal.
- **API keys use the explicit OpenAI provider**, stored under `openai` and selected with `--provider openai`.
- **With an API key, Codex is pointed at the task's broker** using only a phantom token.

## The login

- **`porelo vault login codex --dry-run`** previews the login without starting it.
- **A real `porelo vault login codex`** asks for the browser/device-code step.
- **Its temporary plaintext-file exposure** is limited to the
  [accepted login collection route](https://github.com/porelo-ai/porelo-codex/blob/main/doc/decisions.md#login-collection),
  not ordinary tasks.
- **`porelo vault import codex --provider chatgpt` copies the ChatGPT sign-in Codex holds** as the ChatGPT
  record, `oauth`, with its end and the account id a call carries. Porelo never renews an import: the copy shares
  its refresh token with Codex's own session, which a renewal would end, so the record keeps neither that token
  nor the renewal client. Import again, or sign in with `porelo vault login codex`, once it ends.

## What has passed

| Check | Against |
|---|---|
| Session continuation across a stop and restart, with an API key | Porelo 0.5.1~snapshot.343 |
| The model picker's waiting screen | Porelo 0.5.1~snapshot.343 |
| Idle and busy wake | Porelo 0.5.1~snapshot.343 |
| Attended device-code login | |
| A brokered ChatGPT model turn with no real token in the container | |
| Host renewal of the ChatGPT sign-in | |

## The task's usage

Porelo's broker sees every request the task sends its provider and every answer, and counts what each answer
reports, with the model and the tools called. It reads no provider's format itself. The adapter declares which
requests generate, and reads each answer with `read-usage`, from what the broker saw, never from the agent's own
output. Codex speaks Responses, to ChatGPT and to OpenAI alike, whose answers report input, cache reads,
output and reasoning, with no cache writes.
`porelo task status <task>` shows the sums.

## The task profile

- **Task profiles set `CODEX_HOME` to `.codex` in the agent's home.** This includes Codex's temporary helper
  aliases, so help and startup paths stay in the same task profile.
- **Provider integration and any credential store selection** remain separate from this task-local path.

Why it works the way it does:
[the decisions](https://github.com/porelo-ai/porelo-codex/blob/main/doc/decisions.md).
