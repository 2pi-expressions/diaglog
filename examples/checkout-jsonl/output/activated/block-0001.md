# DiagLog inspection

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `checkout-demo/1`
- Thread: `3 main`
- Request/scope/outer: `1/1/0`
- Source: `log/checkout.jsonl:1`

scope opened: checkout

Context:

- `order`: `A-104`

## 2026-12-05T18:00:00Z — DEBUG — `example.diaglog.CheckoutExample`

- Runtime/sequence: `checkout-demo/2`
- Thread: `3 main`
- Request/scope/outer: `1/1/0`
- Source: `log/checkout.jsonl:2`

cart loaded

Context:

- `order`: `A-104`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `checkout-demo/3`
- Thread: `3 main`
- Request/scope/outer: `1/3/1`
- Source: `log/checkout.jsonl:3`

scope opened: payment

Context:

- `order`: `A-104`
- `tenant`: `north`

## 2026-12-05T18:00:00Z — DEBUG — `example.diaglog.CheckoutExample`

- Runtime/sequence: `checkout-demo/4`
- Thread: `3 main`
- Request/scope/outer: `1/3/1`
- Source: `log/checkout.jsonl:4`

calling gateway

Context:

- `order`: `A-104`
- `tenant`: `north`

## 2026-12-05T18:00:00Z — ERROR — `example.diaglog.CheckoutExample`

- Runtime/sequence: `checkout-demo/5`
- Thread: `3 main`
- Request/scope/outer: `1/3/1`
- Source: `log/checkout.jsonl:5`

gateway timed out

Context:

- `order`: `A-104`
- `tenant`: `north`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.buffer`

- Runtime/sequence: `checkout-demo/6`
- Thread: `3 main`
- Request/scope/outer: `1/1/0`
- Source: `log/checkout.jsonl:6`

activation threshold reached

Context:

- `order`: `A-104`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `checkout-demo/7`
- Thread: `3 main`
- Request/scope/outer: `1/3/1`
- Source: `log/checkout.jsonl:7`

scope closed: payment

Context:

- `order`: `A-104`
- `tenant`: `north`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `checkout-demo/8`
- Thread: `3 main`
- Request/scope/outer: `1/1/0`
- Source: `log/checkout.jsonl:8`

scope closed: checkout

Context:

- `order`: `A-104`

