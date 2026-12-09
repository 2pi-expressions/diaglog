# Compact layouts and an import profile

The import reads two files and performs a quiet index check. It uses `openInfoScope` for the whole
operation, `loggedDebug` for both reads and the index check, and `logged(TRACE, ...).applyIntAsInt` for
the nested decode. These calls write the selected boundaries without enabling boundary recording for
the entire application. The index check has only its start and end in the log. The clock advances by
known intervals so profiling results are reproducible. [Application source](src/example/diaglog/CompactImportExample.java)

- [Message-first text](log/message-first.log) uses spaces, automatic quoting, and call-site capture off.
- [Context-first text](log/context-first.log) uses pipes and JSON-quoted text, with
  `captureCallSite(true)`. Its quoted message contains a literal pipe and the message events carry
  the captured application frame. The headers identify the two runs.

From the DiagLog root, run `./gradlew recordCompactImportExample`. To repeat the inspection against
the checked-in files, start in this directory.

```sh
diaglog query --context file=north.csv --full-context --format markdown \
  --out output/north.md log/context-first.log
diaglog profile --format tsv --out output/profile.tsv log/message-first.log
```

[The north file report](output/north.md) shows inherited `job` and `file` context and the captured call
site. [The TSV profile](output/profile.tsv) groups the two `read` and two `decode` calls by their scope
names, includes the quiet index check and shows inclusive and exclusive wall time from the recorded openings and closes.
[Compact text fields](../../docs/users/compact-text-layout.md#decode-the-compact-header) ·
[Profiling interpretation](../../docs/users/scope-profiling.md)
