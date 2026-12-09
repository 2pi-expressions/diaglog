# Use DiagLog with a coding agent

Add the DiagLog repository itself as the `twopi-diaglog` marketplace. Its `diaglog` plugin contains
two independent Agent Skills. The Java skill can recognize opportunities for first-failure evidence
when an agent designs or reviews new code, even in an application that has yet to adopt DiagLog. The
investigation skill starts with the evidence on hand and points out what to record during ordinary
operation when a question cannot be answered.
[Plugin package](../../plugins/diaglog/README.md) · [Agent Skills specification](https://agentskills.io/specification)

## Add the marketplace

Use `2pi-expressions/diaglog` as the marketplace source. To try an existing
checkout, give the marketplace-add command the absolute path to the **DiagLog project root**.
[Source repository](https://github.com/2pi-expressions/diaglog)

| Client | Add the repository | Install the plugin |
| --- | --- | --- |
| Claude Code | `claude plugin marketplace add 2pi-expressions/diaglog` | `claude plugin install diaglog@twopi-diaglog` |
| Codex CLI | `codex plugin marketplace add 2pi-expressions/diaglog` | `codex plugin add diaglog@twopi-diaglog` |
| GitHub Copilot CLI | `copilot plugin marketplace add 2pi-expressions/diaglog` | `copilot plugin install diaglog@twopi-diaglog` |
| Oh My Pi | `omp plugin marketplace add 2pi-expressions/diaglog` | `omp plugin install diaglog@twopi-diaglog` |
| OpenCode | Use a local copy of the DiagLog plugin package. | [Load the skills and commands](#use-the-same-repository-with-opencode). |

[Claude Code marketplaces](https://code.claude.com/docs/en/plugins/create-marketplace) ·
[Codex packaging](https://developers.openai.com/plugins/build/plugins) ·
[Copilot plugin reference](https://docs.github.com/en/copilot/reference/copilot-cli-reference/cli-plugin-reference) ·
[Oh My Pi marketplace](https://github.com/can1357/oh-my-pi/blob/main/docs/skills/authoring-marketplaces.md)

In VS Code, add the same marketplace in the Agent Customizations editor and select `diaglog`.
VS Code can also discover plugins installed by Copilot CLI.
[VS Code agent plugins](https://code.visualstudio.com/docs/agent-customization/agent-plugins)

## What the installed skills can use

The skills carry their own reference files. The Java skill looks up method contracts in the
`javadoc` or `sources` classifier for the version the application actually resolves. The investigation
skill checks the installed CLI's options and works from local logs. If the CLI is missing, it can
still search and report the available evidence. A DiagLog source checkout is unnecessary after installation.
Log timestamps support timelines. For performance profiling, record scope openings and closes so the CLI
or viewer can count calls and estimate inclusive and exclusive wall time. The optional runtime profiler
also measures monotonic wall time and can collect opening-thread CPU time.
[Diagnostic design review](../../plugins/diaglog/skills/diaglog-java/references/diagnostic-design.md) ·
[Local Java reference](../../plugins/diaglog/skills/diaglog-java/references/java-reference.md) ·
[CLI query patterns](../../plugins/diaglog/skills/diaglog-investigate/references/inspect-recordings.md)

## Start a workflow

| Client | Add or improve Java logging | Investigate a recording |
| --- | --- | --- |
| Claude Code | `/diaglog:diaglog-add-logging` | `/diaglog:diaglog-troubleshoot` |
| Codex | `$diaglog:diaglog-java` | `$diaglog:diaglog-investigate` |
| GitHub Copilot CLI | `/diaglog-java` | `/diaglog-investigate` |
| Oh My Pi | `/diaglog:diaglog-add-logging` | `/diaglog:diaglog-troubleshoot` |
| OpenCode | `/diaglog-add-logging` | `/diaglog-troubleshoot` |

Give the logging command an operation and any constraints, such as “instrument the invoice import and
preserve its Logback setup.” Give the investigation command the original files and a symptom, such as
“find what triggered the failure in `logs/worker.jsonl` for job 812.” The investigation uses the
DiagLog CLI on PATH or an existing command distribution when it needs to reconstruct nested context,
whole blocks or scope profiles.
[DiagLog CLI setup](../../cli/README.md#install-and-try-it) ·
[Copilot skill invocation](https://docs.github.com/en/copilot/how-tos/copilot-cli/customize-copilot/add-skills) ·
[Oh My Pi command discovery](https://github.com/can1357/oh-my-pi/blob/main/docs/slash-command-internals.md)

## Use the same repository with OpenCode

OpenCode discovers the packaged skills and prompts through its own project directories. From the Java
project you want to work on, set `DIAGLOG_ROOT` to the absolute path of the DiagLog checkout
and link the packaged files.

```sh
DIAGLOG_PLUGIN="$DIAGLOG_ROOT/plugins/diaglog"
mkdir -p .opencode/skills .opencode/commands
ln -s "$DIAGLOG_PLUGIN/skills/diaglog-java" .opencode/skills/diaglog-java
ln -s "$DIAGLOG_PLUGIN/skills/diaglog-investigate" .opencode/skills/diaglog-investigate
ln -s "$DIAGLOG_PLUGIN/commands/diaglog-add-logging.md" .opencode/commands/diaglog-add-logging.md
ln -s "$DIAGLOG_PLUGIN/commands/diaglog-troubleshoot.md" .opencode/commands/diaglog-troubleshoot.md
```

You can also copy the two complete skill folders and two command files from an available copy of
the package. Include the skills’ `references/` folders so agents can use the packaged guidance locally.
[OpenCode skill discovery](https://opencode.ai/docs/skills/) · [OpenCode commands](https://opencode.ai/docs/commands/)

## Where the package lives

```text
diaglog/
├── .claude-plugin/marketplace.json
├── .agents/plugins/marketplace.json
└── plugins/
    └── diaglog/
        ├── plugin.json
        ├── .claude-plugin/plugin.json
        ├── skills/
        │   ├── diaglog-java/SKILL.md
        │   └── diaglog-investigate/SKILL.md
        └── commands/
            ├── diaglog-add-logging.md
            └── diaglog-troubleshoot.md
```

Claude Code, Copilot and Oh My Pi use the Claude-compatible catalog. Codex uses the catalog under
`.agents/plugins/`. Both catalogs point at `./plugins/diaglog`. Edit the skills and prompts in that
package. Checkout discovery links expose the same files to agents working on DiagLog itself. The two entries
in the checkout’s root `skills/` directory point into the package for existing integrations.
[Portable plugin manifest](../../plugins/diaglog/plugin.json) ·
[Claude-compatible marketplace](../../.claude-plugin/marketplace.json) ·
[Codex marketplace](../../.agents/plugins/marketplace.json)
