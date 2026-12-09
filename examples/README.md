# Runnable DiagLog examples

Each example has its own application source in `src/`, a small original recording in `log/`, and CLI
exports in `output/`. Start with the example that answers your question.

| Example | What to look for |
| --- | --- |
| [Checkout in native JSON Lines](checkout-jsonl/README.md) | An automatic failure activation, a separate explicit activation, and effective context across a nested payment scope. |
| [Compact import and scope timing](compact-import/README.md) | Two layouts for the same work, call-site capture on one run, and a scope profile calculated from the log. |
| [JUL console text](jul-console/README.md) | A real JUL handler, ordinary two-line text and the CLI's named JUL reader. |
| [Logback and two clocks](logback-layout/README.md) | SLF4J backed by Logback, a standard-shaped line, and a typed layout for separate delivery and occurrence times. |
| [Log4j 2 severity projection](log4j2-layout/README.md) | The Log4j 2 level seen through SLF4J and the original DiagLog level recovered from the event context. |
| [Quiet successful siblings](quiet-siblings/README.md) | 5,000 successful items and their nested work, a real heap reading, and the history that survives a later failure. |

Open the recordings and exports directly to explore online. To recreate them from source, use the DiagLog
root Gradle wrapper after contributor setup. Each example's README gives its individual task and the CLI
commands used to create its exports. [Source setup](../docs/contributors/contributor-guide.md#source-setup)

```sh
./gradlew verifyExampleRecordings
```

The ordinary `check` task runs this comparison too. Gradle compiles the examples with Java 17 APIs, runs
each program in its own JVM, and uses the built CLI to inspect the resulting files. Fresh files appear
under `build/example-recordings/<example>/`. CLI exports shorten the build directory prefix to show
relative `log/...` source paths. Verification compares text ignoring platform line endings, the measured
heap values in the retention example, the JVM-assigned main-thread ID in the checkout example, and the
measured delivery clock in the Logback two-clock example.
The checked-in samples retain the actual measurements.

When a change to the outputs is intended, run the refresh task and review the Git diff.

```sh
./gradlew refreshExampleRecordings
git diff -- examples
```

The refresh task copies the newly emitted files from the build directory into the example folders.
The verification task reports extra or missing files as well as content differences.
