# Why DiagLog exists

Diagnostic logs exist mostly for one moment: when something has gone wrong in production and someone has to find
out why. Ordinary logging is configured in a way that leaves them nearly empty at exactly that moment. DiagLog
exists to change that without making every request pay for detail that nobody reads.

Diagnostic logging is not audit logging. An audit log records who did what, for accountability; it has its own
audience, retention and completeness requirements, and must never lose an entry. A diagnostic log records what the
software observed, so that its behavior can be understood. DiagLog is for diagnostic logging only.

## The usual levels hide the evidence

Detailed logging is expensive. Building each message costs time, and writing it costs more, so production systems
run at a level such as `INFO` or `WARN` and discard everything finer. When a failure occurs, the log holds little
more than the error itself.

The usual remedy is to raise the level and try to reproduce the failure. Neither half is reliable:

- the failure may be hard to reproduce, especially when it is intermittent or depends on production data and load;
- nobody knows in advance which loggers need a finer level to show the cause; and
- raising levels broadly produces logs too large to read, and the volume can cause problems of its own.

The level is the wrong axis to configure. What matters is not that some piece of code always logs at some level,
but that all the code involved in a failing operation recorded what it saw, specifically for that operation, and
that this detail is already in the log when the failure happens, without reproducing it.

## Nested work is hard to follow

The second problem is structure. When a call recurses, or one operation runs another, a flat sequence of log lines
does not say which lines belong to which invocation: whether an entry belongs to work called by the previous one,
to a sibling, or to something further up the chain. Programs can log that structure by hand, but the discipline
needed to do it consistently is costly and rarely survives.

## Keep the detail that explains failures

Production logs need enough detail to explain failures at a cost ordinary operation can afford. DiagLog
combines techniques that took shape through practical work on personal and professional projects
going back to around 2000. [How DiagLog came to be](../provenance.md)

1. **Nesting.** Every event belongs to a request, the lifetime of one operation such as an HTTP request, job or
   command, and to the scope that was open when it happened. Scopes nest, and each records the scope it opened
   within, so a reader can tell nested work from siblings without relying on indentation or message wording.
2. **Context shared through nesting.** Values such as a job ID or a tenant are set once, when a scope opens, and
   apply to everything inside it. They are recorded where they change, not repeated on every line, and they are
   restored automatically when the scope closes. Since no event repeats them, none pays again to render or write
   them.
3. **Retroactive detail.** While an operation runs, DiagLog keeps a bounded history of its trace and debug events
   instead of writing them. If the operation succeeds, the history is discarded. If it fails, the error activates
   the history: the scope openings and the retained events are written in their original order, before the error,
   and later events pass through until the operation ends. The detail from before the failure is in the log the
   first time it happens, while the detail that a successful operation never needed is never written.
4. **Lazy messages.** A message is built only when it is written: when its level is enabled, or when a failure
   later brings the retained detail out. Until then, a template with arguments, or a lambda that builds the message,
   costs almost nothing, and an event that is discarded never costs more. Because the message is built after the
   logging call returns, this works when the arguments are immutable values or snapshots taken at the call.
5. **Structured data.** Events and scopes carry named, typed values that tools can filter and join on, separate
   from the message text a person reads.
6. **Convenience.** Scopes are opened with try-with-resources and close themselves, context is built with a
   fluent `with(...)`, and lambdas defer work, so the right pattern is also the easy one to write.

The history is bounded by count and by age, so a long or busy operation cannot exhaust memory. When events are
dropped to stay within the bounds, DiagLog records the gap rather than hiding it.

## Reading the result

A recording is only useful if it can be read. DiagLog writes through the logging library an application already
uses, such as SLF4J with Logback, Log4j 2 or the JDK's logging, and keeps the original order, time and nesting of
every event. Its command-line tool and desktop viewer reconstruct the timeline of one operation, with its inherited
context, from those files. People and coding agents can then ask what happened before a failure and check every
answer against the original records.

## Make the first occurrence diagnosable

AI coding agents can use retained, ordered evidence to investigate a failure when it first happens.
That use revived the idea of sharing DiagLog. The same scope boundaries can also show where time
goes, making lightweight profiling another reason to give operations explicit lifetimes.
[Agent plugin](agent-plugin.md) · [Scope profiling](scope-profiling.md)

## Where to go next

- The [README](../../README.md) shows how DiagLog fits into an application.
- The [tutorial](tutorial.md) builds a first recording step by step.
- The [query guide](query-guide.md) shows how to read one.
