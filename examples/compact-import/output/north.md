# DiagLog inspection

## 2026-12-05T18:00:00.002Z — DEBUG — `diaglog.scope`

- Runtime/sequence: `import-pipe/2`
- Scope: `1`
- Source: `log/context-first.log:3`

scope opened: read

Context:

- `job`: `import-42`
- `file`: `north.csv`

## 2026-12-05T18:00:00.008Z — TRACE — `diaglog.scope`

- Runtime/sequence: `import-pipe/3`
- Scope: `2`
- Source: `log/context-first.log:4`

scope opened: decode

Context:

- `job`: `import-42`
- `file`: `north.csv`

## 2026-12-05T18:00:00.012Z — INFO — `example.diaglog.CompactImportExample`

- Runtime/sequence: `import-pipe/4`
- Scope: `3`
- Source: `log/context-first.log:5`

rows | decoded

Context:

- `job`: `import-42`
- `file`: `north.csv`

Call site: example.diaglog.CompactImportExample.lambda$read$2(CompactImportExample.java:116)

## 2026-12-05T18:00:00.012Z — TRACE — `diaglog.scope`

- Runtime/sequence: `import-pipe/5`
- Scope: `3`
- Source: `log/context-first.log:6`

scope closed: decode

Context:

- `job`: `import-42`
- `file`: `north.csv`

## 2026-12-05T18:00:00.014Z — DEBUG — `diaglog.scope`

- Runtime/sequence: `import-pipe/6`
- Scope: `2`
- Source: `log/context-first.log:7`

scope closed: read

Context:

- `job`: `import-42`
- `file`: `north.csv`

