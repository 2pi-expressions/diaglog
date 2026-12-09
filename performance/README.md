# DiagLog performance and retention tests

Use this module to measure the production logging library and its optional provider wrappers without filesystem or
network variance. The JMH runs report throughput, latency, allocation and GC, including the relative cost of
optional call-site capture through each supported provider. Development-machine results serve as comparisons
for the measured workloads. A separate fixed-heap stress task
checks that closed-scope bookkeeping does not grow with the total number of scopes in a running operation.

Run the benchmark and stress tasks from the [DiagLog build](../README.md). See the
[qualification guide](../docs/contributors/runtime-qualification.md) for commands, workloads and how to interpret results.
