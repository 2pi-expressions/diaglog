# DiagLog — agent route

Use the project-owned [`diaglog-java` skill](plugins/diaglog/skills/diaglog-java/SKILL.md) for integration work. Its `.agents` and
`.claude` entries are live adapters, not separately maintained copies.

Start with the [README](README.md) and [documentation](docs/README.md).

Preserve the separation between lifecycle/buffering policy and the destination's logging library. The API and
runtime name no logging library: library-specific code lives in the provider modules, and reaches the core only
through `DiagSink`, `DiagAmbientContext`, `DiagProviderCapture` and `DiagLoggingLibrary`. A delayed record retains the
immutable context and sequence assigned when it was created. Never evaluate a lazy message unless the record is
actually delivered. Never drop scope-boundary records silently: an overflow must either activate delivery or emit
explicit gap evidence while preserving structural records.

Use Gradle only. Do not introduce a concrete logging provider into this library. Unit tests may use an in-memory
`DiagSink`; no mocking framework is allowed.

<!-- BEGIN 2PI CODE HUMANIZER -->
## 2pi Code Humanizer

Before compiling or running tests after any Java edit, run `./gradlew :humanizerCheck` from the build root. If there are repairable findings, run `./gradlew :humanizerRepair` and review the diff. Resolve remaining diagnostics as directed by their `fix` lines and rerun `./gradlew :humanizerCheck` until it reports zero findings and errors.
<!-- END 2PI CODE HUMANIZER -->
