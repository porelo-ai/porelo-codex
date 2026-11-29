# Using Codex

## Sign in with your ChatGPT account

You want Codex to work with your ChatGPT account, its default provider.

1. Run `porelo vault login codex`. To see first what it will do, run it with `--dry-run`.
2. Open the link it shows, `https://auth.openai.com/codex/device`, in any browser.
3. Sign in and enter the one-time code it shows. The code expires after 15 minutes.
4. Wait until the login command finishes.

You sign in once: Porelo keeps the sign-in on this machine and renews it. Device-code login must be
enabled in the account's security settings or allowed by its workspace.

## Sign in with an OpenAI API key

You have an OpenAI API key instead.

1. Run `porelo vault put openai`, as `porelo providers` names it.
2. Type the key. It is not shown.
3. Start tasks with `--provider openai`.

## Start a task

You want Codex to work on one of your repositories.

```
porelo project default add <address>
porelo task start <name> -p default -r <repository> --agent codex
```

- **The address** is where the repository is cloned from and where its approved work goes.
- **The name after `-r`** is shown by `porelo project default list`.

In detail: [how the sign-in is collected, what has passed and the task profile](details.md).
