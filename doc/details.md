# Codex CLI adapter in detail

The adapter is discovered through Porelo's published agent protocol. Its package supplies the
adapter executable and bill of materials; a task image downloads the pinned Codex CLI and code-mode
host archives and verifies each digest before extraction.

The adapter builds and is discovered by Porelo. Its OpenAI API-key setup points Codex at the task's
broker using only a phantom token; session continuation across a stop and restart, the model
picker's waiting screen, and idle and busy wake pass against Porelo 0.5.1~snapshot.343. ChatGPT
is the default provider. The adapter declares device-code login and collects its OAuth record
for host-side vault storage, account routing and renewal. Attended device-code login, a brokered
ChatGPT model turn with no real token in the container, and host renewal pass.
API keys use the explicit OpenAI provider. The adapter requires Porelo 0.5.1~snapshot.317 or
newer to read attended session metadata and unattended final replies through the published selectors.

`porelo vault login codex --dry-run` previews login without starting it. A real
`porelo vault login codex` asks for the browser/device-code step. Its temporary plaintext-file
exposure is limited to the [accepted login collection route](decisions.md#login-collection), not
ordinary tasks. Store API keys under `openai` and select `--provider openai` for API-key tasks.

Task profiles set `CODEX_HOME` to `.codex` in the agent's home. This includes Codex's temporary helper aliases,
so help and startup paths stay in the same task profile. Provider integration and any credential
store selection remain separate from this task-local path.

Why it works the way it does: [the decisions](decisions.md).
