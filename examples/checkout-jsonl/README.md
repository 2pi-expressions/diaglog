# Checkout with automatic and explicit activation

The checkout program records three orders with DiagLog's native JSON Lines sink. The first order's
payment error activates its retained history automatically. The second order calls `activate()` to
record a manual review. The successful third order records its ordinary INFO message.
[Application source](src/example/diaglog/CheckoutExample.java) · [Native recording](log/checkout.jsonl)

From the DiagLog root, run `./gradlew recordCheckoutJsonlExample`. To repeat the inspection against the
checked-in `log/` files, start in this directory with the `diaglog` launcher on your PATH.

```sh
diaglog query --block-min-level error --full-context --format markdown \
  --out output/failure.md log/checkout.jsonl
diaglog query --block-activation any --full-context --format markdown \
  --out-dir output/activated log/checkout.jsonl
```

- [Failure report](output/failure.md) contains the first checkout and nested payment block, including
  the DEBUG messages that preceded the error. The payment events show the inherited order ID and
  the tenant set by the nested scope.
- [Automatic activation](output/activated/block-0001.md) and
  [explicit activation](output/activated/block-0002.md) are the two matching outermost operations.
  The successful third operation appears in the raw log.

The program fixes the occurrence clock so the example can be rebuilt exactly. Sequence numbers
still establish the original event order. [Complete block queries](../../cli/README.md#export-complete-operations)
