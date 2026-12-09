// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagLevelCriteria;
import com.twopiexpressions.diaglog.DiagValue;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Composable typed selection over ordered normalized events and reconstructed context.
 */
public final class DiagQuery {
    /**
     * Earliest accepted timestamp, inclusive.
     */
    private final @Nullable Instant from;

    /**
     * Latest accepted timestamp, exclusive.
     */
    private final @Nullable Instant until;

    /**
     * Minimum accepted level.
     */
    private final @Nullable DiagLevelCriteria minimumLevel;

    /**
     * Optional category expression.
     */
    private final @Nullable Pattern category;

    /**
     * Optional message expression.
     */
    private final @Nullable Pattern message;

    /**
     * Required effective-context entries.
     */
    private final Map<String, String> context;

    /**
     * Creates a typed conjunction of common query criteria.
     *
     * @param from earliest accepted timestamp, inclusive
     * @param until latest accepted timestamp, exclusive
     * @param minimumLevel minimum accepted level
     * @param category optional category regular expression
     * @param message optional message regular expression
     * @param context required effective-context entries
     */
    public DiagQuery(
        @Nullable final Instant from,
        @Nullable final Instant until,
        @Nullable final DiagLevelCriteria minimumLevel,
        @Nullable final Pattern category,
        @Nullable final Pattern message,
        final Map<String, String> context
    ) {
        if (from != null && until != null && !from.isBefore(until)) {
            throw new IllegalArgumentException("from must be earlier than until");
        }
        this.from = from;
        this.until = until;
        this.minimumLevel = minimumLevel;
        this.category = category;
        this.message = message;
        this.context = Map.copyOf(context);
    }

    /**
     * Selects matching events while replaying every context transition.
     *
     * @param events ordered events
     *
     * @return immutable matching events
     */
    public List<DiagEvent> select(final List<DiagEvent> events) {
        return selectMatching(events, event -> true);
    }

    /**
     * Adds exact named-scope and same-lifetime event-order criteria to the ordinary event predicates.
     *
     * @param events ordered native events including scope openings and marker messages
     * @param withinScope exact name of an enclosing scope, or null for any scope
     * @param after nearest earlier marker message, or null for no lower bound
     * @param before nearest later marker message, or null for no upper bound
     *
     * @return immutable matched events, excluding the marker records
     *
     * @throws DiagInspectionException when the recording lacks required scope evidence
     * @throws IllegalArgumentException when the two markers use the same message
     */
    public List<DiagEvent> select(
        final List<DiagEvent> events,
        @Nullable final String withinScope,
        @Nullable final String after,
        @Nullable final String before
    ) {
        if (withinScope == null && after == null && before == null) {
            return select(events);
        }
        return selectMatching(events, new DiagRelativeSelection(events, withinScope, after, before)::matches);
    }

    /**
     * Applies the complete query after replaying even records filtered out of the result.
     *
     * @param events restored events
     * @param relative scope and sequence selection, or an always-true predicate
     *
     * @return immutable matched events
     */
    private List<DiagEvent> selectMatching(final List<DiagEvent> events, final Predicate<DiagEvent> relative) {
        final List<DiagEvent> selected = new ArrayList<>();
        final DiagContextReplay replay = new DiagContextReplay();
        for (final DiagEvent event : events) {
            if (!context.isEmpty() && !event.getBasis().hasContextData()) {
                throw new DiagInspectionException(
                    "context criteria require native DiagLog scope data: "
                    + event.getSource() + ':' + event.getSourceLine()
                );
            }
            final Map<String, DiagValue> effective = replay.apply(event);
            if (matches(event, effective) && relative.test(event)) {
                selected.add(event);
            }
        }
        return List.copyOf(selected);
    }

    /**
     * Streams metadata matches as JSON Lines after restoring event order and checking recorded scope references.
     *
     * <p>The budget applies separately to estimated reorder state and live opening coordinates. No effective
     * context maps or selected event lists are retained. The first match is flushed promptly. A failure can
     * follow already written rows. The caller owns the writer.</p>
     *
     * @param files normalized original recordings in physical input order
     * @param maximumLateness allowed deferred delivery interval
     * @param memoryBudget estimated byte limit for each retained state component
     * @param providerZone zone used for provider delivery timestamps without an offset
     * @param output destination for JSON records
     *
     * @throws IllegalArgumentException when the query requires effective context
     * @throws DiagInspectionException when ordering, resource, or scope validation fails
     * @throws IOException when input or output cannot be read or written
     */
    public void writeStreamingJsonLines(
        final List<Path> files,
        final Duration maximumLateness,
        final long memoryBudget,
        final ZoneId providerZone,
        final Writer output
    ) throws IOException {
        writeStreamingJsonLines(files, maximumLateness, memoryBudget, new DiagInputTime(providerZone, null), output);
    }

    /**
     * Streams metadata matches as JSON Lines using the supplied provider clock settings.
     *
     * @param files normalized original recordings in physical input order
     * @param maximumLateness allowed deferred delivery interval
     * @param memoryBudget estimated byte limit for each retained state component
     * @param time source zone and optional source date
     * @param output destination for JSON records
     *
     * @throws IllegalArgumentException when the query requires effective context
     * @throws DiagInspectionException when ordering, resource, or scope validation fails
     * @throws IOException when input or output cannot be read or written
     */
    public void writeStreamingJsonLines(
        final List<Path> files,
        final Duration maximumLateness,
        final long memoryBudget,
        final DiagInputTime time,
        final Writer output
    ) throws IOException {
        writeStreamingJsonLines(files, maximumLateness, memoryBudget, new DiagInputOptions(time, null), output);
    }

    /**
     * Streams metadata matches as JSON Lines using the supplied input settings.
     *
     * @param files normalized original recordings in physical input order
     * @param maximumLateness allowed deferred delivery interval
     * @param memoryBudget estimated byte limit for each retained state component
     * @param options source settings for provider timestamps and headerless compact files
     * @param output destination for JSON records
     *
     * @throws IllegalArgumentException when the query requires effective context
     * @throws DiagInspectionException when ordering, resource, or scope validation fails
     * @throws IOException when input or output cannot be read or written
     */
    public void writeStreamingJsonLines(
        final List<Path> files,
        final Duration maximumLateness,
        final long memoryBudget,
        final DiagInputOptions options,
        final Writer output
    ) throws IOException {
        if (!context.isEmpty()) {
            throw new IllegalArgumentException("--stream does not support --context; use the ordinary query");
        }
        final DiagScopeCheck openings = new DiagScopeCheck(memoryBudget);
        final JsonLinesOutput rows = new JsonLinesOutput(output);
        final DiagReorderer reorderer = new DiagReorderer(
            maximumLateness,
            memoryBudget,
            event -> {
                openings.accept(event);
                if (matches(event, Map.of())) {
                    rows.write(event);
                }
            }
        );
        try {
            options.read(files, reorderer, /* boundedLines= */ true);
            reorderer.finish();
        } catch (final UncheckedIOException outputFailure) {
            throw new IOException(
                "cannot write streaming results: " + outputFailure.getCause().getMessage(), outputFailure
            );
        }
        output.flush();
    }

    /**
     * Parses repeated context equalities while rejecting duplicate keys.
     *
     * @param criteria expressions in KEY=VALUE form
     *
     * @return immutable required context
     */
    @SuppressWarnings("PMD.UseConcurrentHashMap") // Command execution is confined to one picocli invocation.
    public static Map<String, String> parseContextCriteria(final List<String> criteria) {
        final Map<String, String> result = new LinkedHashMap<>();
        for (final String criterion : criteria) {
            final int separator = criterion.indexOf('=');
            if (separator <= 0) {
                throw new IllegalArgumentException("context criteria require KEY=VALUE");
            }
            final String key = criterion.substring(0, separator);
            final String previous = result.put(key, criterion.substring(separator + 1));
            if (previous != null) {
                throw new IllegalArgumentException("context key repeated: " + key);
            }
        }
        return Map.copyOf(result);
    }

    /**
     * Creates an unrestricted query.
     *
     * @return query that accepts every structurally valid event
     */
    public static DiagQuery all() {
        return new DiagQuery(null, null, null, null, null, Map.of());
    }

    /**
     * Tests one event and its effective context against every configured criterion.
     *
     * @param event candidate event
     * @param effective effective context
     *
     * @return whether every criterion accepts it
     */
    private boolean matches(final DiagEvent event, final Map<String, DiagValue> effective) {
        return (
            (from == null || !event.getTimestamp().isBefore(from))
            && (until == null || event.getTimestamp().isBefore(until))
            && (minimumLevel == null || minimumLevel.includes(event.getLevel()))
            && patternAccepts(category, event.getCategory())
            && patternAccepts(message, event.getMessage())
            && context.entrySet().stream().allMatch(
                entry -> {
                    final DiagValue actual = effective.get(entry.getKey());
                    return actual != null && actual.hasLogString(entry.getValue());
                }
            )
        );
    }

    /**
     * Applies an optional full-string or substring regular expression.
     *
     * @param pattern optional expression
     * @param value candidate text
     *
     * @return whether the expression is absent or finds a match
     */
    private static boolean patternAccepts(@Nullable final Pattern pattern, final String value) {
        return pattern == null || pattern.matcher(value).find();
    }

    /**
     * Writes one record at a time and releases the first result without waiting for the writer's buffer to fill.
     */
    private static final class JsonLinesOutput {
        /**
         * Destination owned by the caller of the query.
         */
        private final Writer writer;

        /**
         * Whether the first result has already been delivered.
         */
        private boolean started;

        /**
         * Creates the per-invocation output cursor.
         *
         * @param writer destination for serialized rows
         */
        private JsonLinesOutput(final Writer writer) {
            this.writer = Objects.requireNonNull(writer, "output");
        }

        /**
         * Encodes one original event without constructing a complete output document.
         *
         * @param event selected ordered event
         *
         * @throws UncheckedIOException when the destination cannot be written or flushed
         */
        private void write(final DiagEvent event) {
            try {
                writer.write(DiagEventCodec.writeJsonLine(event));
                writer.write('\n');
                if (!started) {
                    writer.flush();
                    started = true;
                }
            } catch (final IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
    }
}
