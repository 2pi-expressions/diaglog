# TinyLog with DiagLog

Add `com.2pi-expressions:diaglog-provider-tinylog` when you want a TinyLog writer to retain responsibility for
formatting and output. Enable DiagLog buffering and capture only where the application benefits from that extra
diagnostic work.

Create the DiagLog manager with `TinylogDiagLog.manager(configuration, destination)`. To enrich calls made
directly through TinyLog, configure a TinyLog writer that delegates to
`TinylogDiagLog.wrap(manager.providerCapture(), destination)`. Install it on the producing thread and set
`writingthread=false` for TinyLog's dispatch to that writer. The wrapper refuses delivery on a different
thread because scope and callback state belongs to the producer. The application keeps ownership of the
destination and closes it when work is complete.

Add the `diaglog.level` and optional `diaglog.callSite` context values to your layout. The standard TinyLog
thread on a replayed record describes the delivery thread. `diaglog.thread` carries the original numeric ID.
The provider suite uses TinyLog's normal native logger and configured writer, and verifies both native and
DiagLog emission. [Provider layout and setup](../docs/users/provider-layouts.md) · [TinyLog writer configuration](https://tinylog.org/extending/)
