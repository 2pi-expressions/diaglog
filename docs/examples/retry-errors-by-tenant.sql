-- SPDX-FileCopyrightText: 2026 The DiagLog Authors
-- SPDX-License-Identifier: Apache-2.0

-- Load diaglog-query.sql once in the same DuckDB session.
-- @start region="retry-counts"
SELECT context_text(e, 'tenant') AS tenant, count(*) AS errors
FROM diaglog_events e
WHERE level_at_least(e, 'ERROR')
  AND within_scope(e, 'checkout')
  AND between_events(e, 'retry started', 'retry ended')
GROUP BY tenant
ORDER BY tenant;
-- @end
