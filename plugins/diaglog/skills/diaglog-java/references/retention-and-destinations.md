# Choose retention and a recording destination

## Keep routine work affordable

The default policy delivers ordinary INFO or higher promptly, activates on
ERROR or higher, and includes WARN or higher retained events at an
unactivated outer close. Provider filters also apply. Set initial bounds based
on request concurrency, expected detailed events per request, and the burst
the destination can absorb when activated. Entry counts are bounds on records,
so keep captured values and suppliers small as well.

| Choice | Use it when |
| --- | --- |
| `immediateThreshold(...)`, `activationThreshold(...)`, `closePassthroughThreshold(...)` | Choose independent severity criteria for ordinary delivery, history activation, and successful closure. Use `DiagLevelCriteria.OFF` to disable a threshold where appropriate. |
| `activateCurrentBranch(true)` | A failing nested branch and its enclosing context explain the incident. The branch release can include needed ancestor history, while unrelated branches stay pending. |
| `discardSuccessfulNestedHistory(true)` | Once an unactivated child succeeds, its unpublished details can be discarded. Earlier successful branches may supply evidence for some later failures, so decide at the operation boundary. |
| `maxBufferedRecords(...)`, `maxStructuralRecords(...)`, `perThreadLimits(...)`, `globalLimits(...)` | Bound ordinary and structural records at different scopes. Use `DiagBufferLimits.of(records, age, scopes)` for thread and manager limits. A zero age disables that time bound. |
| `overflowPolicy(...)` | Choose between discarding detail with gap evidence and activating early. Include overflow evidence in investigations and verify the resulting output and memory profile. |
| `captureCallSite(true)` | Original producer frames matter enough to pay for the stack walk on submitted messages. |
| `recordScopeBoundaries(true)` or a selected boundary level | Quiet scopes need actual opening and closing records for counts or wall-time reconstruction. A per-scope level limits the extra output. |

## Preserve the existing provider and write the necessary evidence

- Use the default JDK destination or an adapter to the provider the application
  already operates. Through SLF4J, select the existing binding and keep its
  rolling and appenders. Use an optional provider wrapper only where direct
  third-party events need capture or need to activate the same retained history.
  Put the capture wrapper on the producing thread, before async dispatch, and
  ensure each event passes it once.
- For full scope queries, choose a native DiagLog compact or JSON Lines
  recording when the matching distribution provides that sink. These formats
  preserve typed scope context and activation evidence. Scope-aware
  inspection classes come with the inspection tooling. Verify their availability
  before adding them as dependencies. An application can also implement a
  `DiagSink` using the public API when it already owns a structured destination.
- For a traditional provider layout, keep the existing log usable and include
  any required diagnostic fields the adapter provides. `DiagFields` in the
  exact-version API lists reserved names. Preserve runtime/run identity,
  original sequence and occurrence time, scope ancestry, context changes,
  activation, and gap evidence when a downstream tool needs them. Retain
  matching opening records across rotation. A provider timestamp can be
  delivery time, and ordinary text cannot reconstruct a topology that was not
  recorded.
- Keep logical structured data separate from prose. Use the provider's actual
  throwable output. Put the cause in a dedicated exception field or argument
  rather than embedding stack text in a message. Pass structured values for
  normal encoding at the output boundary.
- Check the destination's filters and category mappings. A lower-severity
  ancestor opening may be required to interpret a selected nested scope. If
  provider filters discard it, change the filter or choose appropriate boundary
  levels for the relevant scopes. Run a real quiet call and real first failure
  through the selected provider before counting on that evidence in production.
