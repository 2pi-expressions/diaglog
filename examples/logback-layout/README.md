# Logback output with two clocks

The application calls DiagLog through its SLF4J destination. A real Logback configuration writes
each selected event to two files. The JVM selects the Logback binding explicitly.
[Application source](src/example/diaglog/LogbackExample.java) · [Provider configuration](src/logback.xml)

- [Standard-shaped text](log/logback.log) writes the fixed DiagLog time from the SLF4J key-value pair, then thread, level,
  logger, and message. Shape-based inspection reads the displayed time using Logback's ordinary
  provider evidence model.
- [Two-clock text](log/two-clocks.log) writes the Logback event's wall time and DiagLog's recorded
  occurrence time. The warning contains an additional pipe in the message.

The custom `%occurrence` conversion reads the event's `diaglog.timestamp` key-value pair.
[Logback converter](src/example/diaglog/OccurrenceConverter.java)

From the DiagLog root, run `./gradlew recordLogbackLayoutExample`. To repeat the inspection in this
directory, use the named reader for the ordinary shape and describe the custom fields for the second file.

```sh
diaglog query --input-format logback --min-level warn --format markdown \
  --out output/warnings.md log/logback.log
diaglog query --input-layout 'delivery:iso occurrence:iso level logger message' \
  --input-separator pipe --min-level warn --format markdown \
  --out output/two-clocks.md log/two-clocks.log
```

The [ordinary report](output/warnings.md) shows the warning. The [two-clock report](output/two-clocks.md)
labels both times. Its query clock is occurrence time, and the literal pipe in the final message is
preserved. The provider delivery sample varies between runs.
[Typed input layouts](../../docs/users/cli-options.md#read-a-custom-provider-layout)
