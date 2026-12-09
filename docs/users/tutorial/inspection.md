# Capture and inspect real logs

[Previous, context and lifetimes](../api-guide.md) · [All chapters](README.md) · [Next, query reference](../query-guide.md)

A failure may appear near the end of a file even though its debug entries were created much earlier. Those entries
may also have inherited context from a scope opening elsewhere in the log. Keep the original event time, sequence,
runtime identity and scope events in everyday recordings so you can recover both the order and the context later.

## Try it with a sample recording

Use an unpacked DiagLog command distribution and save the [checkout recording](../../../examples/checkout-jsonl/log/checkout.jsonl)
locally. The checkout example runs three orders and records automatic and manual activation.
With its launcher on your PATH, run the failure query.

```sh
diaglog query --block-min-level error --context tenant=north \
    --full-context --format markdown --out failures.md checkout.jsonl
```

Open `failures.md` and find `gateway timed out`. Look for the outer checkout, the preceding DEBUG messages,
and the order ID inherited by the payment scope. Change `--out failures.md` to `--out-dir failures` to get
one Markdown file per matching outermost block.
[Checkout source and exports](../../../examples/checkout-jsonl/README.md) · [CLI setup](../../../cli/README.md#install-and-try-it)

## Search an existing service log

If you already have a supported JUL, Logback, Log4j 2, or Spring Boot text file, start with the evidence its
header supplies.

```sh
diaglog query --min-level warn --format markdown service.log
```

For time-only headers, supply the recording date. The supported-layout guide includes examples of
the headers and explains which timestamps and thread fields survive.
[Supported inputs](../../../inspection/README.md#supported-inputs) · [JUL](../../../examples/jul-console/README.md) ·
[Logback](../../../examples/logback-layout/README.md) · [Log4j 2](../../../examples/log4j2-layout/README.md)

## Choose how to record

- For a quick experiment, use the JDK logger. It requires only the API and runtime JARs. Configure the regular
  JUL logger and destination levels to accept the detail you want after activation.
- To integrate with a service's existing logging stack, configure the [SLF4J binding](../java-dependencies.md)
  and select its sink during setup. Wrap the destination through the matching adapter if you want DiagLog
  coordinates on third-party events. Keep the wrapper before async delivery.
- For precise scopes and context, choose [compact text](../compact-text-layout.md) or
  [native JSON Lines](../tutorial.md#produce-native-inspection-input). Both record scope links, typed context,
  and structured exceptions. Try the [compact profiling walkthrough](../scope-profiling.md) with ordinary scoped logs.

A compact provider layout is useful for people reading raw logs. The more the layout drops, the less the
inspector can recover. For production layout fields, review [the provider guide](../provider-layouts.md).

## Ask a specific question

If you are contributing from source, run the native recording example and install the command from the project root. Search for the operation and
a value recorded on an enclosing scope.

```sh
./gradlew :inspection:runNativeInspectionExample :cli:installDist
./cli/build/install/diaglog/bin/diaglog query \
    --context requestId=request-42 --context entity.name=Dolly \
    --format markdown --full-context inspection/build/events.jsonl
```

Then try narrowing by logger or level and use `--within-scope`, `--after` and `--before` when one event explains
another. Use `reorder` when you need a timeline for a report or the chronological records for another tool.
Use `query --stream` on a large recording for its supported time, severity, category and message filters. That
mode handles an input stream with bounded memory. The ordinary query supports effective scope context, which
requires replaying scope changes. [Query examples and limits](../query-guide.md)

The [desktop viewer](../../../viewer/README.md) helps explore scopes visually and inspect an entry's effective context.
When handing an investigation to an agent, include the selected recording range, what went wrong, and a known
context value. Keep the file and line in the results so the agent can cite the original event.
