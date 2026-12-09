# JUL's two-line text

This program sends two DiagLog events through `JulDiagLog.sink()` and a real JDK `StreamHandler`.
`DiagJulConsoleFormatter` writes the time and source on one line, followed by the JUL level and
message. The program enables call-site capture so the source includes the reporting method.
[Application source](src/example/diaglog/JulConsoleExample.java) · [Original JUL log](log/jul.log)

From the DiagLog root, run `./gradlew recordJulConsoleExample`. To repeat the inspection in this
directory, run the named JUL reader.

```sh
diaglog reorder --input-format jul --out output/ordered.jsonl log/jul.log
diaglog query --input-format jul --min-level warn --format markdown \
  --out output/warnings.md log/jul.log
```

[Ordered observations](output/ordered.jsonl) retain source lines and the JUL evidence available to the
CLI. The [warning report](output/warnings.md) selects JUL's `WARNING` as DiagLog `WARN`.
Use a compact or native recording when an investigation needs typed scope inheritance.
[JUL layouts](../../provider-jul/README.md)
