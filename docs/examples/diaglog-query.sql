-- SPDX-FileCopyrightText: 2026 The DiagLog Authors
-- SPDX-License-Identifier: Apache-2.0

-- Standalone DuckDB example for one native recording with opening and event-local context.
-- Set diaglog_recording before loading this file.
SET threads = 2;
SET memory_limit = '128MiB';
SET max_temp_directory_size = '0B';

CREATE TEMP VIEW diaglog_recorded_events AS
SELECT runtimeId AS runtime_id, sequence, kind, level, message,
       requestSequence AS request_sequence, scopeSequence AS scope_sequence,
       outerScopeSequence AS outer_scope_sequence, timestamp AS occurred_at,
       contextAdditions::MAP(VARCHAR, JSON) AS additions, contextRemovals AS removals, basis,
       formatVersion AS format_version,
       getvariable('diaglog_recording') AS source, ordinality AS source_line
FROM read_json(
    getvariable('diaglog_recording'),
    format = 'newline_delimited',
    columns = {
        runtimeId: 'VARCHAR', sequence: 'UBIGINT', kind: 'VARCHAR', level: 'VARCHAR',
        message: 'VARCHAR', timestamp: 'VARCHAR', requestSequence: 'UBIGINT',
        scopeSequence: 'UBIGINT', outerScopeSequence: 'UBIGINT',
        contextAdditions: 'JSON', contextRemovals: 'VARCHAR[]', basis: 'VARCHAR', formatVersion: 'INTEGER'
    }
) WITH ORDINALITY;

-- Refuse input that would require a different evidence or replay contract.
SET VARIABLE diaglog_opening_context_valid = (
    SELECT CASE WHEN EXISTS (
        SELECT 1
        FROM diaglog_recorded_events
        WHERE format_version IS DISTINCT FROM 1
           OR kind NOT IN ('MESSAGE', 'SCOPE_OPENED', 'SCOPE_CLOSED', 'SCOPE_FAILED', 'BUFFER_GAP')
           OR (basis IS NOT NULL AND basis <> 'NATIVE')
    ) THEN error('This example requires native version 1 with scope boundaries and no explicit context changes')
    ELSE true END
);

CREATE TEMP MACRO diaglog_apply_context(inherited, additions, removals) AS
    map_concat(
        map_from_entries(list_filter(map_entries(inherited), lambda item: NOT list_contains(removals, item.key))),
        additions
    );

CREATE TEMP VIEW diaglog_scopes AS
WITH RECURSIVE openings(runtime_id, request_sequence, scope_sequence, scope_names, context) AS (
    SELECT runtime_id, request_sequence, scope_sequence,
           [substr(message, length('scope opened: ') + 1)], additions
    FROM diaglog_recorded_events
    WHERE kind = 'SCOPE_OPENED' AND outer_scope_sequence = 0 AND starts_with(message, 'scope opened: ')
    UNION ALL
    SELECT s.runtime_id, s.request_sequence, s.scope_sequence,
           list_append(outer_scope.scope_names, substr(s.message, length('scope opened: ') + 1)),
           diaglog_apply_context(outer_scope.context, s.additions, s.removals)
    FROM diaglog_recorded_events s
    JOIN openings outer_scope
      ON s.runtime_id = outer_scope.runtime_id
     AND s.request_sequence = outer_scope.request_sequence
     AND s.outer_scope_sequence = outer_scope.scope_sequence
     AND s.scope_sequence > outer_scope.scope_sequence
    WHERE s.kind = 'SCOPE_OPENED' AND starts_with(s.message, 'scope opened: ')
)
SELECT * FROM openings;

CREATE TEMP VIEW diaglog_events AS
SELECT e.runtime_id, e.sequence, e.kind, e.level, e.message, e.occurred_at, e.source, e.source_line,
       e.request_sequence, e.scope_sequence,
       CASE WHEN e.request_sequence = 0 AND e.scope_sequence = 0 THEN []::VARCHAR[] ELSE s.scope_names END
           AS scope_names,
       CASE
           WHEN e.request_sequence = 0 AND e.scope_sequence = 0 THEN e.additions
           WHEN s.context IS NOT NULL THEN diaglog_apply_context(s.context, e.additions, e.removals)
       END AS effective_context
FROM diaglog_recorded_events e
LEFT JOIN diaglog_scopes s USING (runtime_id, request_sequence, scope_sequence);

CREATE TEMP MACRO diaglog_level_rank(level_name) AS
    list_position(['FINEST', 'TRACE', 'DEBUG', 'CONFIG', 'INFO', 'WARN', 'ERROR', 'FATAL'], level_name);

CREATE TEMP MACRO level_at_least(event, threshold) AS
    coalesce(
        diaglog_level_rank(struct_extract(event, 'level'))
            >= CASE WHEN threshold = 'ALL' THEN 1 ELSE diaglog_level_rank(threshold) END,
        false
    );

CREATE TEMP MACRO context_present(event, key_name) AS map_contains(struct_extract(event, 'effective_context'), key_name);

CREATE TEMP MACRO context_value(event, key_name) AS
    map_extract_value(struct_extract(event, 'effective_context'), key_name);

CREATE TEMP MACRO context_text(event, key_name) AS json_extract_string(context_value(event, key_name), '$');

CREATE TEMP MACRO within_scope(event, scope_name) AS list_contains(struct_extract(event, 'scope_names'), scope_name);

CREATE TEMP MACRO diaglog_same_lifetime(candidate, marker) AS
    struct_extract(candidate, 'runtime_id') = struct_extract(marker, 'runtime_id')
    AND struct_extract(candidate, 'request_sequence') = struct_extract(marker, 'request_sequence')
    AND struct_extract(candidate, 'scope_sequence') = struct_extract(marker, 'scope_sequence');

CREATE TEMP MACRO between_events(event, start_message, end_message) AS
    start_message <> end_message
    AND (struct_extract(event, 'kind') <> 'MESSAGE' OR struct_extract(event, 'message') NOT IN (start_message, end_message))
    AND (
        SELECT arg_max(marker.message, marker.sequence)
        FROM diaglog_recorded_events marker
        WHERE diaglog_same_lifetime(event, marker)
          AND marker.kind = 'MESSAGE'
          AND marker.message IN (start_message, end_message)
          AND marker.sequence < struct_extract(event, 'sequence')
    ) = start_message
    AND (
        SELECT arg_min(marker.message, marker.sequence)
        FROM diaglog_recorded_events marker
        WHERE diaglog_same_lifetime(event, marker)
          AND marker.kind = 'MESSAGE'
          AND marker.message IN (start_message, end_message)
          AND marker.sequence > struct_extract(event, 'sequence')
    ) = end_message;
