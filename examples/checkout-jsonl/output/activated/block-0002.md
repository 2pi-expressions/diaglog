# DiagLog inspection

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `checkout-demo/9`
- Thread: `3 main`
- Request/scope/outer: `9/9/0`
- Source: `log/checkout.jsonl:9`

scope opened: checkout

Context:

- `order`: `A-105`

## 2026-12-05T18:00:00Z — DEBUG — `example.diaglog.CheckoutExample`

- Runtime/sequence: `checkout-demo/10`
- Thread: `3 main`
- Request/scope/outer: `9/9/0`
- Source: `log/checkout.jsonl:10`

review selected for audit

Context:

- `order`: `A-105`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.buffer`

- Runtime/sequence: `checkout-demo/11`
- Thread: `3 main`
- Request/scope/outer: `9/9/0`
- Source: `log/checkout.jsonl:11`

explicit activation

Context:

- `order`: `A-105`

## 2026-12-05T18:00:00Z — INFO — `example.diaglog.CheckoutExample`

- Runtime/sequence: `checkout-demo/12`
- Thread: `3 main`
- Request/scope/outer: `9/9/0`
- Source: `log/checkout.jsonl:12`

review documented

Context:

- `order`: `A-105`

## 2026-12-05T18:00:00Z — TRACE — `diaglog.scope`

- Runtime/sequence: `checkout-demo/13`
- Thread: `3 main`
- Request/scope/outer: `9/9/0`
- Source: `log/checkout.jsonl:13`

scope closed: checkout

Context:

- `order`: `A-105`

