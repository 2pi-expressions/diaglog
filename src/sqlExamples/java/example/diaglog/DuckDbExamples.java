// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Qualifies the published DuckDB examples against the original documentation recording.
 */
public final class DuckDbExamples {
    /**
     * Prevents construction of an executable namespace.
     */
    private DuckDbExamples() {
    }

    /**
     * Executes the published helper and investigation scripts in the same in-memory DuckDB session.
     *
     * @param arguments unused command-line arguments
     *
     * @throws IOException if a published script cannot be read
     * @throws SQLException if DuckDB refuses an example
     */
    @SuppressFBWarnings(
        value = "SQL_NONCONSTANT_STRING_PASSED_TO_EXECUTE",
        justification = "Runs three fixed, checked-in documentation scripts. No external SQL input is accepted."
    )
    public static void main(final String[] arguments) throws IOException, SQLException {
        try (
            Connection connection = DriverManager.getConnection("jdbc:duckdb:");
            Statement query = connection.createStatement()
        ) {
            query.execute("SET VARIABLE diaglog_recording = 'docs/examples/query-events.jsonl'");
            query.execute(read("diaglog-query.sql"));
            try (ResultSet matches = query.executeQuery(read("retry-failures.sql"))) {
                if (
                    !matches.next() || matches.getLong("source_line") != 10
                    || !"gateway timeout".equals(matches.getString("message")) || matches.next()
                ) {
                    throw new AssertionError(
                        "retry selection must return the late gateway timeout at physical line 10"
                    );
                }
            }
            try (ResultSet counts = query.executeQuery(read("retry-errors-by-tenant.sql"))) {
                requireCount(counts, "north");
                requireCount(counts, "south");
                if (counts.next()) throw new AssertionError("the grouped query returned an extra tenant");
            }
        }
    }

    /**
     * Reads the exact script linked from the query guide.
     *
     * @param file example file name within the project documentation
     *
     * @return SQL source
     *
     * @throws IOException if the example cannot be read
     */
    private static String read(final String file) throws IOException {
        return Files.readString(Path.of("docs/examples", file));
    }

    /**
     * Asserts the documented grouped result in its published order.
     *
     * @param results cursor positioned before the expected row
     * @param tenant expected grouping key
     *
     * @throws SQLException if the cursor cannot be read
     */
    private static void requireCount(final ResultSet results, final String tenant) throws SQLException {
        if (!results.next() || !tenant.equals(results.getString("tenant")) || results.getLong("errors") != 1) {
            throw new AssertionError("expected exactly one error for " + tenant);
        }
    }
}
