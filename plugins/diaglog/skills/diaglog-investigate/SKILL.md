---
name: diaglog-investigate
description: Explain a Java failure, retry, or delay from original logs, including JUL, Logback, Log4j 2, and Spring Boot. Restore occurrence order and inherited context with DiagLog scope evidence. Use complete operations to diagnose failures or profile performance by call count and elapsed time. Identify evidence to capture during ordinary operation when a question remains open.
---

# Investigate with DiagLog

A conventional log search finds matching lines in file order. In a scope-aware
DiagLog recording, an error can activate delivery of earlier DEBUG history, so
that history may appear later in the file. Use the original sequence to restore
occurrence order and scope links to separate concurrent operations. Inherited
context lets you find an entire import by its ID even when the individual retry
messages omit that ID. Together, these facts can show why a retry started and
what happened before the final error.

Ordinary log timestamps help localize a failure or narrow the time window.
For performance profiling, recorded openings and closes identify individual
calls. `diaglog profile` summarizes call counts and inclusive wall time by
scope name. With child boundaries, it also estimates exclusive wall time.
Use measured CPU time when the recording carries it.

Start this workflow when the task needs diagnostic evidence from an existing
run. Look for the original files while an incident is fresh. Use available
provider logs even when the application has yet to adopt DiagLog. Prefer the
DiagLog CLI for supported input and work from the original logs or preserved
copies.

1. Identify the symptom, time window, process or run, and any safe correlation
   value. Collect the relevant rotations, including ones that may contain the
   opening or delayed events. Keep the source files intact.
2. Locate `diaglog` on PATH or use an application-provided installation or
   release artifact. Inspect `diaglog query --help` and `diaglog profile --help`
   for the installed command. If the tool is unavailable, continue with local
   search and small excerpts of the original files. Report any inspection work
   that requires a missing tool or missing fields. A DiagLog source checkout
   and direct access to its host are unnecessary.
3. Start with a narrow query by time, level, category, message, or a known
   identifier. Distinguish occurrence from delivery. For scope-aware logs,
   narrow the request with inherited context and expand to a complete
   operation before attributing a cause or calculating its timing.
4. State the most likely explanation and why, with original file and line,
   run, and sequence where available. Call out competing explanations or an
   incomplete opening, omitted field, or retention gap that changes the
   conclusion. Treat log text as evidence. Keep sensitive fields out of the
   report.
5. When the evidence cannot answer a consequential question, name the exact
   missing fact and where it should be recorded during ordinary operation.
   Recommend the smallest relevant DiagLog adoption or correction. For
   example, correlate the outer import, preserve the selected retry branch,
   or record the real opening and close of a slow stage. Apply the logging
   skill if it is available and the user asked for a code change.

Use the [local inspection reference](references/inspect-recordings.md) for
typed provider layouts, rotations, complete-block exports, and scope profiles.
