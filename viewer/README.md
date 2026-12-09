# DiagLog desktop viewer

Use the desktop viewer to follow the events that led to a failure. Browse the scope tree and select an event
in the table to see its message, inherited context, and exception details. The table restores the original
event order even when some records were written late. Both interfaces use the same
[inspection library](../inspection/README.md).

## Open a recording

Unpack the desktop ZIP and run `bin/diaglog-viewer` using Java 17 or newer. The release workflow builds and
checks the application on Linux x86-64. The ZIP includes JavaFX, and the Linux desktop session needs GTK 3.
Pass paths, directories, or quoted globs. The
[compact import log](../examples/compact-import/log/context-first.log) contains an import and its nested reads.

```sh
diaglog-viewer context-first.log
```

Select **Query…** to set time, severity, category, message, context, scope name, and before/after criteria.
Use the block severity and activation controls to show complete matching top-level blocks in the scope tree
and event table. Select a row to inspect source, failure details, and inherited context. Toggle **Effective context**
to control those fields in the details and in exports.

Use **Export…** to choose JSON Lines, JSON, YAML, or Markdown. Save one combined file, or choose a directory,
base filename, or `{index}` pattern for complete block exports. Exports use the restored query order. The quick
filter is a temporary table search over the result. Use **Query…** to change what is exported.
[Shared query behavior and limits](../cli/README.md#export-complete-operations)

## Build and run from source

Use the [contributor setup](../docs/contributors/contributor-guide.md#source-setup), then run:

```sh
./gradlew :viewer:installDist
./viewer/build/install/diaglog-viewer/bin/diaglog-viewer docs/examples/scope-profile.log
./gradlew :viewer:distZip
```

Run `./gradlew :viewer:desktopTest` in a desktop session or use
`xvfb-run -a ./gradlew :viewer:desktopTest` on Linux. This exercises real JavaFX controls.

The build selects the current platform. Run the build and the desktop test on that platform to qualify it.
The archive name ends in `linux`, `linux-aarch64`, `mac`, `mac-aarch64`, or `win`. Launch it with
`bin/diaglog-viewer` on Linux and macOS or `bin\diaglog-viewer.bat` on Windows.
Use `-Pdiaglog.javafxPlatform=PLATFORM` to assemble a ZIP for a different platform.
[JavaFX 21 platform requirements](https://openjfx.io/highlights/21/)

The viewer loads the event table and scope tree in memory. Use the CLI to narrow large recordings before
opening the resulting selection.

The viewer opens supported JUL, Logback, Log4j 2, and Spring Boot text logs as well as compact DiagLog text
and native JSON Lines. Pass `--input-date` for ordinary headers with time of day and no date. For a compact
rotation without its preamble, launch the viewer with `--compact-run RUN_ID` or `--compact-header HEADER`.
Choose a built-in reader with `--input-format` or declare custom typed columns with `--input-layout`.
[Supported inputs](../inspection/README.md#supported-inputs) ·
[Custom provider layouts](../docs/users/cli-options.md#read-a-custom-provider-layout) ·
[Header fields and column map](../docs/users/compact-text-layout.md#decode-the-compact-header) ·
[Recover a compact rotation](../docs/users/compact-text-layout.md#read-a-rotation-without-a-preamble)

Choose **Scope profile…** to view observed scope counts and inclusive and exclusive timings for the current query result. See [scope profiling](../docs/users/scope-profiling.md) for recording requirements and how to interpret the numbers.
