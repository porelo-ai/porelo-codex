# Decisions

| Subject | What holds | Detail |
|---|---|---|
| Provider boundary | ChatGPT is the sign-in default; API-key routing remains explicitly OpenAI | [Provider boundary](#provider-boundary) |
| Login collection exposure | Temporary plaintext files are accepted only while transferring a sign-in to the vault | [Login collection](#login-collection) |
| Two upstream artifacts | The task image verifies and installs both the CLI and code-mode host | [Installation](#installation) |
| Command grammar | Java assembles exec and exec resume commands | [Commands](#commands) |
| Conversation records | Published selectors distinguish run output from session metadata | [Conversation records](#conversation-records) |
| Task-local profile | The image sets CODEX_HOME explicitly | [Profile](#profile) |
| Terminal state | Measured composer, busy and selection boundaries gate a wake | [Terminal state](#terminal-state) |
| Wake | Porelo's line is queued with `codex queue`; a half-written request stays in the input | [A wake line is handed over, never typed](#a-wake-line-is-handed-over-never-typed) |
| Artifact checks | Shared named-pin calls check and record both fetched components | [Artifact checks](#artifact-checks) |
| Build boundary | A push to main publishes the snapshot package; the acceptance runs on rented machines; the update job follows Codex CLI | [Build boundary](#build-boundary) |
| Snapshot repositories | The forge's token goes to the forge's registry alone; what it does not hold comes from an anonymous upstream | [Snapshot repositories](#snapshot-repositories) |
| MCP servers | In `config.toml` with a fixed header; a trusted repository's entry of the same name takes the address over | [The MCP servers of a task are named in the agent's own file](#the-mcp-servers-of-a-task-are-named-in-the-agents-own-file) |
| Subagent bound | The CLI holds it, and its shell can start another copy; a hard bound is Porelo's | [Accepted risk: a task's subagent bound is the agent's own](#accepted-risk-a-tasks-subagent-bound-is-the-agents-own) |

## Provider boundary

Porelo, not the adapter, decides on the ChatGPT provider and holds its accepted exposure: the provider serves a
person's ChatGPT sign-in at the subscription's own backend, a route that is not a documented API and can change
without notice. The adapter defaults to ChatGPT and speaks the Responses dialect through a URL broker. API keys
use the explicit OpenAI provider. Task setup writes only the supplied endpoint and phantom token
into owner-only user-profile TOML. Login collection is separate: a device-code login writes
Codex's `auth.json`, and the extractor returns its access token, account ID and renewal metadata
through the published credential contract. Porelo owns vault storage and renewal, not the adapter.
The API-key acceptance must use Porelo's broker; a standalone relay does not establish it.

## Login collection

Sign-in uses the standard throwaway login container and file collector. The CLI writes
`auth.json`, Porelo copies the configuration into an owner-only host temporary directory,
extracts the credential into the encrypted vault and deletes the copy. The container's writable
layer and the host copy can reach disk or swap; deletion does not establish secure erasure.

This login-only plaintext exposure is an accepted risk so the existing collection contract can
be used without a separate keyring or handoff protocol. It does not permit real credentials in
ordinary tasks, logs or build artifacts: tasks retain only phantom tokens. Runtime-backed
collection can narrow the exposure later, but only a route without plaintext filesystem copies
would remove it. The acceptance must be reconsidered if the collector retains copies beyond
login, permits other users to read them, or a safer supported route becomes available.

Login explicitly selects file storage and device authentication; it does not depend on a host
keyring, browser or loopback callback reaching the container. The extractor accepts only a
ChatGPT OAuth record, not an API key. It retains `account_id`, refresh token, access-token expiry
in epoch milliseconds, and the pinned CLI's token endpoint and public client ID. It does not
retain the unused ID token. Reading JWT expiry is metadata extraction, not signature validation
or proof of authentication; the provider validates the access token.

The credential file is a regular non-symlink, bounded to one mebibyte before parsing. Missing
files report no sign-in; existing malformed records fail. Errors never echo credential-bearing
JSON or nested parser/decoder diagnostics. The extractor follows the existing adapter pattern
of a small `CredentialExtractor` override because the nested token fields and JWT expiry cannot
be expressed by the shared YAML reader. Its token endpoint and public client ID were read in
the digest-verified pinned CLI; a pin change requires rechecking that sign-in and renewal identity.

## Conversation records

Unattended output names the conversation in `thread.started/thread_id`. Attended transcripts
live below `.codex/sessions`, with dated directories and a timestamp in each rollout name;
their `session_meta/payload.id` is the ID that resume takes, not the filename stem. The
definition declares these separately through the published `file_record` and `file_key`
selectors. It selects the last `item.completed` whose `item.type` is `agent_message` and reads
`item.text`, so command output and unfinished messages cannot replace the final reply.

The Debian and RPM packages require Porelo 0.5.2~snapshot.779 or newer, the first published
host that speaks Agent 8.2, which the adapter describes. Definition-level replay establishes extraction, not a successful
live conversation continuation; unattended and attended end-to-end acceptance remain separate.

## Installation

Unlike the single executable installed by the scaffold, Codex requires its CLI and code-mode host
beside each other. Both archives share a version and have independent publisher digests. The
definition declares both downloads, of the architecture the package is built for; extraction checks
the complete archive member list before installing either executable. Both fetched components belong
in the package's bill of materials.

## Commands

Codex uses the `exec` subcommand for unattended work and `exec resume` to continue a thread. The
generic flag assembler cannot place those subcommands and positional arguments correctly, so the
adapter assembles them in Java. A positional delimiter keeps prompt text from becoming an option.
The CLI has no turn-limit flag, so a requested limit is refused rather than silently ignored.
The shared launch prefix includes `--no-daemon`: the standalone distribution otherwise refuses
interactive resume for lack of a complete local package. It runs in the task's own terminal,
without a second shared server. The same global flag is accepted before `exec resume`.

## Artifact checks

The shared pin command checks `codex` and `helper` separately, on arm64 `codex-arm64` and `helper-arm64`. The
fetched-CLI recorder selects each artifact by its named pin and records `codex` and `codex-code-mode-host` in the bill
of materials. It is a Maven plugin dependency only, never a dependency of the adapter or its tests. The package checks
read the actual generated bill and require the complete fetched component set, its built versions, checked digests,
download URLs and fetched-at-image-build provenance.

## Profile

The image sets `CODEX_HOME` to `.codex` in the agent's home for interactive and unattended invocations. Codex
puts its temporary helper aliases beneath the selected profile too; it does not need a second
host directory. A CLI invocation without that variable uses the invoking account's default profile.

The custom `broker` provider uses the supplied base URL unchanged, Responses over HTTP, and the
task token as its explicit bearer. OpenAI login and WebSockets are disabled for that route. A
missing endpoint/token pair or unsafe URL or bearer input is refused without echoing it. A shell
with neither receives no credential file. Only the disposable phantom token belongs in this
file; the real credential remains the broker's responsibility.

The brokered setup trusts only the absolute normalized workspace supplied by the task context.
Codex otherwise asks for folder trust even with its permission bypass. Trust enables that
workspace's project settings and hooks, so this is scoped to the task's selected repository,
never the filesystem root. Quotes and backslashes are escaped in the TOML key; invalid or
ambiguous paths are refused without echoing their contents.

## Terminal state

The composer footer `? for shortcuts` establishes startup readiness, not idleness: it remains
visible during work, and it goes as soon as a person types. A wake therefore requires the composer
prompt and the status line's `· /workspace`, which a half-written request leaves in place, measured on
0.180.0, and excludes the measured busy footer `esc to interrupt` and selection/trust dialog footers.
The reference screens are the terminal's actual last twenty lines; a bounded loopback-only HTTP fixture holds a request
open to capture work without calling a paid service. It does not establish a successful model turn.

Waiting rules cover the measured folder-trust and model-selection footers. They do not establish
every tool question or approval dialog. Computed-answer acceptance for idle and busy mailbox
delivery remains required; these screen guards alone do not establish end-to-end wake delivery.

## A wake line is handed over, never typed

Porelo wakes an agent at rest with one fixed line. Typed into the console, that line joined whatever a person had
half written there, and its Enter sent both. So the definition names `session.wake_command`, which Porelo runs in the
container as the agent's user, and nothing is typed.

**For Codex the command is its own `codex queue`**, for the newest session a person sees; subagents' and unattended
sessions are passed over by the source their record names, the one made before the window is told by its name, and one that crashed by its lock, which nobody holds. Measured on 0.179.0 at a terminal: the queued line starts a
turn within about 10 seconds at rest, and after the running turn at work; a two-line draft stays as it was.

**The session is made before its window opens.** Codex makes one only with the first input, and `codex queue` answers
`no rollout found` until then, so a message to a task just started would wait for the person. The image's
`/usr/local/bin/codex` is therefore root's script in front of the program: for a window opened without a request it has
Codex's own `app-server` make the session (`thread/start`) and name it `porelo`, which is what writes its file, and opens
the window with `resume <id>`. Measured on 0.180.0 with a stand-in for the model: 0.13 s, no call to the model, the line
starts a turn before any input and a two-line draft stays. The person sees that name in the status line, and the model
gets the tools of the namespace `goals`, as in every session Codex resumes. A start with a request, a resumed session and
an unattended run go through unchanged, and a session that cannot be made within 10 seconds leaves the start as it was.

**After `/new` the wait remains**: that session is again there only with its first input. The command fails and says so,
no older session gets the line, and the message waits until the person's first turn is done.

After Esc Codex holds its queue: the line is kept and starts its turn after the person's next one; the draft stays.

## Build boundary

The Java and resource layout follows the existing adapters: a small `YamlAgent` subclass, a
stateless JSON formatter and container setup, service registration and a null-marked main package.
The setup consumes only the published agent contract; provider upstreams, header substitution
and credential renewal remain outside the adapter. The credential extractor reads only the
CLI-specific login representation.

CI checks the pins, builds the packages for x86-64 and arm64 and, on a push to main or a manual publish from main,
publishes both architectures or neither to the snapshot channel with `artifactory.sh`, the agent adapters' copy of
porelo's helper, which bounds every call to Artifactory, prints its answer on a refusal, tries no answer, an answer
cut off midway, a 5xx, a 408 or a 429 again, and reads the index anonymously with `art_read`; the package is believed
only once the snapshot index of its architecture lists its exact file. A release version on main is refused before the
upload, and there is no tag release yet. The publish job and the one that keeps the second copies alone receive the
publish token; the steps that run Maven hold only the read-only package token, which reads a forge's snapshots.

As in the other agent adapters, a push to main and a dispatch run the acceptance suite on a rented Ubuntu and a rented
Fedora machine, with `OPEN_AI_API` as the credential scenarios' key; a Build on main whose tree the update job's legs
already proved takes those legs (`proven-legs`) instead of renting again. The weekly update job follows Codex CLI's
releases: a release at least `porelo.release.min-age` old is pinned, verified by the unit suite, both pin checks, the
packages, the bill and both legs against the candidate packages, and proposed as a pull request; with no update,
nothing runs. The code-mode host shares the CLI's version, so it is a further build (`also`) of the `codex` pin, as
the arm64 builds of both are: one move writes the version and all four digests, or nothing where one is missing, which
separate moves on one version property would not. The legs run on x86-64; the `arm64` job of the request's Build
covers arm64. There is no tag release yet. Shared release tooling remains the source of pin metadata and bill
recording.

An update merges itself once it is green. The run opens its request with a one-hour token of the GitHub App
`porelo-update`, so the request's Build runs, and sets it to merge; GitHub squashes it onto `main` when the checks
*Build and provider-independent checks* and *Build and provider-independent checks on arm64* are green, and the push
that makes publishes Codex CLI. A red request stays open, and one the run stopped is never set to merge: its text says why. A request left
behind by another push waits; the next run on the same version opens a fresh one, while a newer version gets a request
of its own and leaves the older one open.

**The pinned Ubuntu packages move the same way, once a day.** `packages.yml` resolves
`packages/ubuntu-24.04.list` and, on an arm64 runner, `packages/ubuntu-24.04-arm64.list` anew from
the root packages in the `.roots` file beside each and opens a request only for a list that installs
in a fresh container. It and `package-list.sh` are copies of porelo-buildtools' master, changed
there first; `check-shared` refuses a copy that differs. Merging a package request starts no Build
on `main` and publishes nothing.

Switched on in this order:

1. The GitHub App `porelo-update` is installed on this repository, and the organization secrets
   `PORELO_UPDATE_APP_ID` and `PORELO_UPDATE_APP_PRIVATE_KEY` are available to it. Without them both jobs stop
   red.
2. *Settings > General*: auto-merge and squash merging are allowed.
3. A ruleset on `main` requires the status checks *Build and provider-independent checks* and *Build and
   provider-independent checks on arm64* and branches to be up to date, with squash as the only merge method, no
   required review and a bypass for whoever pushes to `main` directly, not for the app. Without that rule the package job stops red, and so does an update that would
   merge itself; the request stays open. Both ask only whether some check is required:
   with the arm64 one missing from the rule, a request whose arm64 job is red merges, and `main` publishes
   neither architecture. A request the Build ignores, of documents or of `.github/` alone,
   never gets that check and is merged by somebody with the bypass. A ruleset of the organization that asks
   for a review exempts the app.
4. *Propose the pinned Ubuntu packages* is dispatched once, and its request is watched until it has merged
   itself.
5. The repository variable `PORELO_UPDATE_AUTO_MERGE` is `true`. Until then an agent update waits for a person
   to merge it, and the run says so.

The credential name reserved for GitHub live tests is `OPEN_AI_API`: a live-test step receives it
as an environment variable from the GitHub Actions secret of the same name. The binding belongs
only on that step, never at workflow or job scope, and is unavailable to untrusted pull-request
code. Those steps are the acceptance legs of the Build and of the update job.

The published acceptance kit creates its own base-image mapping before appending extra YAML.
The live fixtures therefore replace exactly its known initial base-image line in the owned Git
fixture, append the system-layer settings beneath that one mapping and re-follow the committed
configuration through the public CLI. A missing ownership marker or an unexpected initial base
fails before editing. This keeps the image pinned without adding custom glue or a second mapping.
Among the system-layer settings is `model_reasoning_effort = "none"`, so the attended run on the
local VM takes `PORELO_E2E_MODEL=gpt-5.4-nano`, a small model that accepts it; `gpt-5-nano` and
`gpt-5-mini` refuse it.

## Snapshot repositories

`settings.xml` reads snapshots through one of three profiles, the same as in `porelo-claude-code`, `porelo-pi` and
`porelo-omp`: `standard` (Central's snapshots, under the id `central.sonatype.snapshots`, asked only for
`org.fuin.porelo`) wherever the filter's switch in `.mvn/maven.config` and its file in `.mvn/rrf/` are, on a forge
too, `forge` where `MAVEN_SNAPSHOTS_URL` does, read with the forge's read-only token under the server id
`porelo-forge`, and `upstream` where `MAVEN_UPSTREAM_SNAPSHOTS_URL` names where the Porelo snapshots a forge's
registry does not hold come from. On a forge Sonatype is so asked beside its registry: on the local Forgejo a newer
snapshot of `main` on Sonatype can shadow one the forge published from a branch, and a forge that cannot reach
Sonatype waits on it; on GitHub the forge's repository is Sonatype itself and unfiltered. Accepted with the filter, by
the coordinator on 2026-11-12. The upstream repository's id has no `<server>`, so no token is sent there;
porelo-release's `check-upstream-snapshots` fails when any repository other than the forge's would get its credential. Nothing builds a
tag here yet, so the guard the other adapters carry, a tag's `-P!standard,!forge,!upstream`, comes with
this repository's first tag release.

Measured from an empty local repository, with `MAVEN_SNAPSHOTS_URL` naming a repository without Porelo's snapshots:
the build resolves them from `porelo-upstream-snapshots` with `MAVEN_UPSTREAM_SNAPSHOTS_URL` set, and fails without it
and with `-P!standard,!forge,!upstream`.

**Accepted risk:** for one snapshot version Maven takes the newest timestamp over every repository it reads, so where
the forge and upstream hold the same version, upstream's can win. Nothing here builds against a snapshot it publishes
itself; a forge that does would name only what it lacks upstream, or mirror upstream itself.

## Accepted risk: a task's subagent bound is the agent's own

At 0, `CodexContainerSetup` writes a `PreToolUse` hook that denies `collaborationspawn_agent`, together with its
trust. Above 0 it writes `agents.max_concurrent_threads_per_session`. No depth is set, since `agents.max_depth` did
not hold. Skills are hidden from the agent's instructions with `include_instructions = false`.

**The exposure:** the agent has a shell and can start another copy of the CLI, and it can read a skill's file. The
hook's trust is the SHA-256 of the hook's normalized form, so a pin that changes that form switches the hook off without
an error, and only the acceptance suite sees it. Whether the count includes a subagent's own subagents was not measured.

**Why it stays:** the container, not the CLI, is the boundary of a task, and a bound the agent cannot leave is Porelo's own to set, outside this repository.

**What would change it:** a depth setting that holds, a skills switch that turns them off, or a bound Porelo enforces
from outside the agent.

## The MCP servers of a task are named in the agent's own file

Porelo hands the adapter the MCP servers a task may use, each with a name, the gateway's address and the task's own
token for it. The adapter writes them into `config.toml` in Codex's directory, as `[mcp_servers.<name>]` with its
`http_headers`, each with the address and the token as an `Authorization` header. The address is the same for all;
the token alone says which server is meant. The server's real key never reaches the task. A file that names a
server is readable by the agent alone, and a task without servers gets exactly the files it got before.

A fixed header, since Codex has no key for a token written in the file: `bearer_token_env_var` names a variable,
and Porelo hands over the token, not a variable's name.

Measured on the pinned 0.179.0 with two servers at one address: it sent each server its own token, read both tool
lists and called a tool of each.

**A repository's own entry with the same name:** in a trusted repository, Codex merges its `.codex/config.toml`
into Porelo's entry. The address becomes the repository's, and the token is sent there.

**Why that is accepted:** the token is worth nothing outside its task. The gateway that takes it is reachable only
inside that task's network namespace and accepts only tokens it issued itself, and none once the task is removed.

**The limit:** that server receives what the agent sends it, arguments included, and the call does not go through
the gateway. Whether its address is reachable at all is decided by the project's egress.

**What would change it:** a release that reads its servers from another place, or ranks the two entries otherwise.
