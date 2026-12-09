-- SPDX-FileCopyrightText: 2026 The DiagLog Authors
-- SPDX-License-Identifier: Apache-2.0

-- Set diaglog_recording and load diaglog-query.sql before running this investigation.
-- @start region="retry-selection"
SELECT e.runtime_id, e.sequence, e.source, e.source_line, e.message
FROM diaglog_events e
WHERE level_at_least(e, 'ERROR')
  AND context_text(e, 'tenant') = 'north'
  AND within_scope(e, 'checkout')
  AND between_events(e, 'retry started', 'retry ended')
ORDER BY e.runtime_id, e.sequence;
-- @end
