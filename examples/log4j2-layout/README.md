# Log4j 2 level projection through SLF4J

This application uses the same DiagLog SLF4J destination as the Logback example with the Log4j 2 binding.
Two real Log4j 2 appenders render the same messages. One writes Log4j's `%level`. The other writes the
original DiagLog level from `%X{diaglog.level}`.
[Application source](src/example/diaglog/Log4j2Example.java) · [Provider configuration](src/log4j2.xml)

Compare the two original files. [The provider level](log/log4j2.log) shows the fatal event as `ERROR`
because SLF4J's highest level is ERROR. [The original level](log/original-level.log) shows `FATAL`
from the captured DiagLog metadata.

From the DiagLog root, run `./gradlew recordLog4j2LayoutExample`. Both files use the shape of the
Log4j 2 UTC console layout, with the DiagLog timestamp supplied through MDC. To repeat the inspection
in this directory, run the same named reader with each file.

```sh
diaglog reorder --input-format log4j2 --format markdown \
  --out output/provider-level.md log/log4j2.log
diaglog query --input-format log4j2 --min-level fatal --format markdown \
  --out output/fatal.md log/original-level.log
```

[The provider report](output/provider-level.md) shows the projected ERROR. The [fatal report](output/fatal.md)
selects the event from the layout that keeps the original severity. [Provider mappings](../../docs/users/levels.md)
