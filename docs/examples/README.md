# Inspection fixtures and SQL

The application examples have their own sources, original recordings, and verified CLI exports.
[Runnable application examples](../../examples/README.md)

Use [scope-profile.log](scope-profile.log) with `diaglog profile` or open it in the viewer. This ordinary
compact text log was produced by an import example without the live profiler. The
[profiling walkthrough](../users/scope-profiling.md) pairs the code, the log, and both kinds of report.

Use [query-events.jsonl](query-events.jsonl) with the DiagLog CLI. In DuckDB, load the shared
[query helpers](diaglog-query.sql) once to run both [retry failures](retry-failures.sql) and
[retry error counts by tenant](retry-errors-by-tenant.sql).
The synthetic recording contains two runtimes that reuse
sequence numbers. All timestamps are equal, and the gateway timeout was physically delivered after the end
of the retry. The fixture also contains a different tenant, a different subtree and an error outside the retry.
The [query guide](../users/query-guide.md) walks through both commands and the expected results.
