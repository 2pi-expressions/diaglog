# Review Java diagnostics before an incident

Use this review when designing a Java operation, adding diagnostics, or checking
whether an existing DiagLog integration will explain a real failure.

## Change the unit of logging from a line to an operation

| Common practice in traditional logging | Design with DiagLog |
| --- | --- |
| A category threshold drops DEBUG and TRACE before a production incident. A global level change or a reproduced run can make the next call verbose. | Retain selected details for the live operation within count and optional age limits. A severity or explicit trigger delivers the relevant history from the first occurrence. A quiet success can discard buffered detail. |
| A correlation ID is put in MDC or copied into every message. | Put a safe operation ID on the enclosing scope. Add narrower values once where they enter scope. Inner work inherits the values and close restores the outer state. Use a captured live scope for a deliberate cross-thread handoff. |
| Free-text “starting” and “finished” messages are paired by matching names and timestamps. | Actual openings, parent links, and closes distinguish individual invocations with the same name, including recursion and retries. Keep the name stable and put the invocation ID or attempt in context. |
| File order or the provider timestamp is assumed to be when the event happened. | Deferred writes may arrive later. A scope-aware recording preserves occurrence time and original sequence independently of delivery. Keep those coordinates through the destination and rotation. |
| Debug detail is added only after a report, or each low-level operation logs constantly. | Agree on what the first failure must explain and record the facts that answer that question during ordinary work. For selected latency or call-count evidence, emit actual scope boundaries at a level the destination accepts. |

Log levels still communicate severity. A scope determines ownership and lifetime.
The DiagLog policy decides when to retain or deliver. The destination decides
where and how to write the selected records. Review all three decisions.

## Place the scopes and context

1. Find the unit the responder will ask about. Open an outer scope at the entry
   to a request handler, command, scheduled run, job, transaction, or message
   consumer. Cover decisions that occur before its first expensive or risky step,
   and close the scope at the operation's real end.
2. Give retries, file reads, changes of subsystem, recursive invocations, or
   independently successful batch items a nested scope when they need their own
   history, context, or timing. Treat one scope per trivial helper as a cost to
   justify. One stable operation name groups repeated calls. Context separates
   files, tenants, attempts, and correlation IDs.
3. Put identifiers, selected modes, failure categories, counters, and other
   search keys in typed context where their validity begins. Keep changing state
   or one-off facts on the specific event or child. If the value can change before
   deferred delivery, capture a small immutable snapshot. Use lazy messages for
   expensive rendering of stable data.
4. Put evidence immediately before decisions with diagnostic consequences.
   Useful facts include which branch was taken, why a retry started, the validation
   rule and category that rejected the input, the chosen destination, or the last
   completed stage. Exclude credentials, payloads containing private data, and
   explicit secrets. Prefer a safe identifier or a deliberately redacted value.

## Make the first failure and slow call explain themselves

- Report an operation failure on its still-open scope with `scope.failure(cause)`
  when that boundary owns the outcome. Preserve the exception and application
  control flow. Throwing through a plain try-with-resources or `logged` callback
  closes the scope. It takes a failure report or an activating log event to deliver
  the history according to policy.
- Decide whether independent sibling work belongs in the evidence. Choose
  whole-operation activation when earlier siblings can explain the failure.
  Choose branch activation and successful-child discard when each item is
  independent and earlier siblings add volume. Discarded history cannot explain
  a later failure, so only purge at a boundary where that tradeoff makes sense.
- Put planned explicit activation at an anomaly that matters even if processing
  continues, such as an unexpected fallback or a retry budget nearing exhaustion.
  If only a known portion of the history is needed for an operational handoff,
  use `scope.flush()`. This writes retained evidence without changing activation.
- For quiet but important duration evidence, use an explicit-level scope such as
  `openDebugScope("decode")` or `loggedDebug("decode", body)`. The selected
  boundaries can survive without delivering the body's buffered detail. An
  opening and actual close establish elapsed wall time. Use a scope profiler when
  configured monotonic duration, thread CPU, or call-site grouping is needed.
- For async work that belongs to the operation, capture its live scope before
  scheduling and attach for the callback, then detach before closing the
  opening scope. For work whose lifetime can outlast the parent, open an
  independent operation and carry a safe correlation ID. Avoid trying to attach
  to an operation after it has ended.

## Review the result with concrete outcomes

Given a new import pipeline, expect one outer scope for the import and one child
per diagnostically useful file operation. Put the import ID on the outer scope,
a safe file ID on each child, and record which validation failed before throwing.
In the success fixture, several harmless item retries should leave only the
intended summary. In the failure fixture, the first failed file should contain
its own lead-up and the needed outer context. If recovering from a corrupt index
can be caused by an earlier file, keep the relevant evidence instead of enabling
unconditional sibling discard.

For a project that already has logging, start the review by asking whether
operation IDs live in context, whether the logger is used early enough to
capture pre-failure decisions, and whether the destination preserves the
coordinates needed to search them. Fix a gap where it originates. A formatter
change cannot recover a decision the application never recorded.
[Java code and version checks](java-reference.md) · [Policy and destination choices](retention-and-destinations.md)
