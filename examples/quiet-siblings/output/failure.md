# DiagLog inspection

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `batch/1`
- Scope: `0`
- Source: `log/siblings.log:2`

scope opened: batch

## 2026-12-05T18:00:00Z — DEBUG — `example.diaglog.QuietSiblingsExample`

- Runtime/sequence: `batch/2`
- Scope: `1`
- Source: `log/siblings.log:4`

batch detail kept for a later failure

## 2026-12-05T18:00:00Z — INFO — `example.diaglog.QuietSiblingsExample`

- Runtime/sequence: `batch/25003`
- Scope: `1`
- Source: `log/siblings.log:3`

heap sampled after successful items

Context:

- `iterations`: `5000`
- `heapUsedBytes`: `5440064`
- `heapLimitBytes`: `32440320`
- `deliveredBeforeSample`: `0`
- `successfulSuppliersEvaluated`: `0`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `batch/25004`
- Scope: `1`
- Source: `log/siblings.log:5`

scope opened: rejected item

Context:

- `item`: `late-order`

## 2026-12-05T18:00:00Z — DEBUG — `example.diaglog.QuietSiblingsExample`

- Runtime/sequence: `batch/25005`
- Scope: `25004`
- Source: `log/siblings.log:6`

checking the rejected order

Context:

- `item`: `late-order`

## 2026-12-05T18:00:00Z — ERROR — `example.diaglog.QuietSiblingsExample`

- Runtime/sequence: `batch/25006`
- Scope: `25004`
- Source: `log/siblings.log:7`

order rejected after validation

Context:

- `item`: `late-order`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.buffer`

- Runtime/sequence: `batch/25007`
- Scope: `25004`
- Source: `log/siblings.log:8`

activation threshold reached

Context:

- `item`: `late-order`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `batch/25008`
- Scope: `25004`
- Source: `log/siblings.log:9`

scope closed: rejected item

Context:

- `item`: `late-order`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `batch/25009`
- Scope: `1`
- Source: `log/siblings.log:10`

scope closed: batch

