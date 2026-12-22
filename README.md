# porelo-codex

<img src="doc/images/crazy-chicken.svg" width="350" alt="Crazy chicken - just hatched">

> **Crazy chicken - just hatched.** Interfaces, formats and even the purpose may change any day. Use it only to try ideas, never to build on.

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

Its documentation: **<https://porelo-ai.github.io/codex/>**.

## Install

Once Porelo's package repository is set up, as Porelo's
[getting started](https://github.com/porelo-ai/porelo/blob/main/doc/getting-started.md) describes:

```
sudo apt install porelo-agent-codex      # or: sudo dnf install porelo-agent-codex
```

## How it works

It is an adapter, not Porelo: it depends on Porelo's published agent API, agent support, agent wire, wire and contracts artifacts alone, never on Porelo's
implementation; a test fails the build when its classes use any other Porelo package. Session, waiting and wake acceptance pass with an OpenAI API key, and a ChatGPT
sign-in is brokered and renewed on the host.

Using it: [doc/using.md](doc/using.md). In detail: [doc/details.md](doc/details.md).

## More

- [build.md](build.md) - building the package, building it in a task, and the attended login acceptance.
- [CONTRIBUTING.md](CONTRIBUTING.md) - how to change it, and [SECURITY.md](SECURITY.md) - how to report a vulnerability.
- [doc/decisions.md](doc/decisions.md) - why it works the way it does, and [the issues](https://github.com/porelo-ai/porelo-codex/issues).

## Licence

GNU General Public License v3.0 or later. See [LICENSE](LICENSE).
