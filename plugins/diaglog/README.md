# DiagLog agent plugin

Use DiagLog to instrument a Java application or investigate a diagnostic recording.

- [diaglog-java](skills/diaglog-java/SKILL.md) guides dependency selection, scoped logging, provider integration,
  and checks against real output.
- [diaglog-investigate](skills/diaglog-investigate/SKILL.md) guides CLI queries, scope profiling, and reporting
  findings with evidence from the original files.

The [command prompts](commands/) start either workflow when the client supports plugin commands.
In Claude Code, install from the repository with `/plugin install diaglog --marketplace 2pi-expressions/diaglog`.
Other clients can add the same marketplace and install `diaglog@twopi-diaglog`.
The installed skills contain their own [diagnostic design review](skills/diaglog-java/references/diagnostic-design.md),
[version-matched Java artifact instructions](skills/diaglog-java/references/java-reference.md),
and [CLI query patterns](skills/diaglog-investigate/references/inspect-recordings.md).
