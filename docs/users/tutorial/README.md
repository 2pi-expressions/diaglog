# DiagLog tutorial chapters

Start with a program that records one small operation. Then tune what the program retains, decide what details
belong in a log, and investigate the recording the same way you would investigate a production incident.

1. [Getting started](../tutorial.md) initializes DiagLog and shows an operation that fails.
2. [Control how much history to retain](retention.md) sets count, elapsed time and scope limits.
3. [Record useful context and control lifetimes](../api-guide.md) works through safe values, lazy messages,
   instance attribution, buffer controls, scope restoration and callbacks.
4. [Capture and inspect real logs](inspection.md) selects a provider, records events, and follows context through
   the timeline with the command line or desktop viewer.

Java signatures and exact member contracts are in the [generated API reference route](../../README.md).
