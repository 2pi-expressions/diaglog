# Discard successful siblings and inspect a later failure

One parent batch runs 5,000 successful sibling items, each with its own nested decode scope. Every decode
submits a lazy DEBUG message. The policy discards unpublished history when each successful nested scope
closes and caps pending ordinary records at eight. Scope-boundary recording is left at its default.
[Application source and policy](src/example/diaglog/QuietSiblingsExample.java)

After that loop finishes, the program checks that the sink has received zero ordinary messages and that
zero successful message suppliers have been evaluated. It then samples JVM heap usage and writes one INFO
record with the iteration count, bytes in use, heap limit and both counters. A subsequent failing item
activates its branch. The compact recording contains the relevant outer context and the rejected item's
detail. [Original recording](log/siblings.log)

From the DiagLog root, run `./gradlew recordQuietSiblingsExample`. The build runs this program in a
separate JVM with a 32 MiB configured heap and the serial collector. To repeat the inspection in this
directory, run these queries.

```sh
diaglog query --message 'heap sampled' --full-context --format markdown \
  --out output/heap.md log/siblings.log
diaglog query --block-activation automatic --full-context --format markdown \
  --out output/failure.md log/siblings.log
```

- [Heap report](output/heap.md) shows `heapUsedBytes` measured by the JVM's memory management bean at
  that point. It measures the whole process heap and varies with allocations and garbage collection.
- [Failure report](output/failure.md) shows the outer history and the rejected item after automatic
  activation. The successful sibling and decode scope messages were never delivered.

The heap sample illustrates this run. The assertion and recording establish the observed retention
behavior. [Choose how much history to retain](../../docs/users/tutorial/retention.md)
