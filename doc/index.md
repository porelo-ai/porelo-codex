# Codex CLI adapter

Runs [Codex CLI](https://github.com/openai/codex) inside [Porelo](https://github.com/porelo-ai/porelo).

- **A hardened container per task**, reaching only what it needs.
- **Your credential stays on the machine**; the task never holds it.
- **Its work waits for your review.**

Sign in once with your ChatGPT account, then give Codex a repository to work on:

```
porelo vault login codex
porelo project default add <address>
porelo task start <name> -p default -r <repository> --agent codex
```

The login shows a link and a one-time code; open the link in any browser, sign in and enter the
code. Device-code login must be enabled in the account's security settings or allowed by its
workspace. With an OpenAI API key instead, store it under `openai` and start the task with
`--provider openai`.

## Install

Set Porelo's package repository up once, as Porelo's
[getting started](https://github.com/porelo-ai/porelo/blob/main/doc/getting-started.md) describes,
then:

```
sudo apt install porelo-agent-codex      # or: sudo dnf install porelo-agent-codex
```

It needs Porelo 0.5.1~snapshot.317 or newer. `porelo agents` lists it at once; nothing has to be
registered.

## How it works

- **The package is the adapter only:** a task image downloads the pinned Codex CLI and code-mode
  host archives and verifies each digest before extraction.
- **The task never holds your credential:** Codex is pointed at the task's broker with a phantom
  token, and Porelo keeps the ChatGPT sign-in on the machine and renews it there.

- Using it: [sign in, start a task and more](using.md).
- In detail: [how it works inside](details.md).
- Why it works the way it does: [the decisions](https://github.com/porelo-ai/porelo-codex/blob/main/doc/decisions.md).
