# Building

Build with GraalVM and `./mvnw -U -B -s settings.xml verify`. The native executable and Debian/RPM
packages are built by `./mvnw -U -B -s settings.xml -Pnative,dist verify`. Main dependencies are the
latest published Porelo agent API and wire snapshot selected by the imported BOM, and `porelo-contracts-base` at the version `porelo.contracts.version` names; no Porelo
implementation checkout is required.

**The packages are for the machine that builds them**: `amd64` and `x86_64` on x86-64, `arm64` and `aarch64` on
arm64, each with the downloads and digests of its own architecture; on any other the build fails. The Build makes
both, installs the arm64 ones beside Porelo's in its `arm64` job, and publishes the two together or neither. The
acceptance suite runs on x86-64. The arm64 bill is published as `porelo-agent-codex-arm64.cdx.json`.

## Building in a task

The root `porelo.yml` drafts the build image: pinned Ubuntu and verified GraalVM and shfmt
downloads, with native-linkage and Debian/RPM packaging tools. It contains tools only; egress,
resource limits, agent selection and credentials belong to the project running the task.

Porelo does not read this repository-image declaration yet. A task-build measurement must derive
an equivalent disposable `project.yml` from its exact image block, outside the repository, and
run the applicable Build commands in that task. This demonstrates the declared toolchain, not
automatic repository-image discovery. GitHub checkout/cache/upload actions and `jdk --github`
are runner-specific: use a commit-scoped handover checkout, the image's pinned JDK and local
package inspection instead. No Maven verification or shared check is exempted.

Use a shell-only task with no model credential. The measured task limits are 5 GiB of memory,
two CPUs and 4,096 processes. Run `./mvnw -B -s settings.xml verify`, resolve `-Pci-tools`,
run the shared document checks, then run `-Pnative,dist verify`, whose check of the fetched
artifacts runs with it, with an explicit local snapshot counter.
Keep packaging online so the bill of materials is produced, inspect both native packages and
the fetched components, and remove only the test's task, project, images and checkout.
The real-task build and retained GitHub package artifacts establish the build-image acceptance;
indexed adapter publication remains gated on provider acceptance by the
[build boundary](doc/decisions.md#build-boundary).

## Acceptance, as a person at a terminal: ChatGPT login

This walk checks the packaged login and vault collection. SSH access, account-local snapshot 323,
adapter discovery, scratch-vault creation, login preview and the device-code page have been run.
Attended terminal readback confirms browser approval, OAuth credential collection and Codex's
signed-in state. A successful login alone does not establish a brokered model turn, renewal,
session continuation or wake delivery.

1. Before arranging the walk, the test maintainer prepares a dedicated account with the exact
   verified Porelo package, this adapter and its ChatGPT provider definition. Record their versions
   and digests. Use the pinned Codex CLI and code-mode host from the adapter definition. Check
   that no other test uses the account and that its tasks are stopped. Use a version with the
   empty-vault startup correction, published in snapshot 320 and verified here against snapshot 323.
2. **Run:** open a private terminal on that account, using an SSH connection with a terminal if remote.
   Put `.local/bin` in your home first on `PATH`, then run `porelo --version`, `porelo agents` and
   `porelo providers`. Check the prepared versions,
   that `codex` is discovered, and that `chatgpt` is available. Stop if a version or definition
   differs from the prepared test. Do not record the terminal during sign-in.
3. **Run:** in that same terminal, create a new private directory and select its vault:

       umask 077
       codex_login_dir=$(mktemp -d "$HOME/codex-login.XXXXXXXX")
       export PORELO_VAULT="$codex_login_dir/vault.bin"
       porelo vault init

   Choose a test passphrase at `New vault passphrase:` and repeat it at
   `New vault passphrase again:`. The terminal displays asterisks. Expect `created` with the new
   path and `unlocked` with the keyring-cache message. Keep this shell open so every remaining command uses this same vault;
   the account's ordinary vault is not the test vault.
4. **Run:** execute `porelo vault login codex --dry-run`. It must preview the Codex login without building or
   starting authentication. The definition requests device-code login with file credential
   collection. Its [temporary plaintext exposure](doc/decisions.md#login-collection) applies during
   the real login.
5. **Run through the device-code page, then cancelled:** execute `porelo vault login codex`.
   If it asks for the vault passphrase, enter it at the masked prompt. Expect `Welcome to Codex`,
   `https://auth.openai.com/codex/device`, and a one-time code that expires in 15 minutes.
   This flow needs no SSH port forward. If the command refuses, hangs or asks an unexpected question,
   stop and report only the nonsecret error. On snapshot 323, Ctrl+C did not cancel this login.
   The verified cancellation route is a second terminal on the same account: find this run's name
   with `podman ps --format '{{.Names}}'`, then run `podman stop --time 5 <that-login-container>`.
   Porelo reports exit 137 with no credential and removes its container. Stop only this run's
   container; read back that it is absent.
6. **Passed attended acceptance:** open the displayed page in a browser, sign into the intended ChatGPT account and enter the
   one-time code there. Device-code login must be enabled in the account's security settings or
   allowed by its workspace. Keep the code, browser credentials and terminal transcript private.
   Return to the terminal and wait for the login command to finish successfully. Do not run a
   second login while the first is pending.
7. **Passed attended acceptance:** execute `porelo vault list` and `porelo agents --json` in the
   same shell. The login reports that `chatgpt` is stored as `oauth`. The list shows `client_id`,
   `expires_at` and `token_url = https://auth.openai.com/oauth/token`; Codex reports
   `credential: chatgpt` and `signed_in: true`, with the vault open.
   The test maintainer checks that expiry and renewal settings
   are present without printing access, refresh or ID tokens or opening `auth.json`. Record only
   pass/fail and nonsecret diagnostics. The maintainer also checks removal of the login container
   and temporary collection directories. A failed collection is not a successful packaged login.
8. **Passed cleanup readback:** stop here. A model request or forced renewal needs its own bounded test and approved budget;
   this walk starts neither. Run `porelo vault lock`, then `unset PORELO_VAULT` before leaving the
   shell. The maintainer retains or removes exactly this test's encrypted vault as agreed, verifies
   no login process/container or temporary plaintext copy remains, and restores the account's
   prepared overrides. Deleting a local copy does not revoke the sign-in or prove secure erasure.

