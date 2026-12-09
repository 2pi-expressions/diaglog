// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagContextChange;
import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagTextToken;
import com.twopiexpressions.diaglog.DiagValue;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Provider-independent, single-line layout for typed DiagLog records. Select its options at destination initialization.
 *
 * @param payloadOrder order of the message and context
 * @param separator delimiter between columns
 * @param quoting quoting policy for text columns
 */
public record DiagTextLayout(PayloadOrder payloadOrder, Separator separator, Quoting quoting) {
    /**
     * Message first, with spaces and automatic bare values.
     */
    private static final DiagTextLayout DEFAULT = new DiagTextLayout(
        PayloadOrder.MESSAGE_FIRST, Separator.SPACE, Quoting.AUTOMATIC
    );

    /**
     * UTC occurrence time displayed at millisecond precision.
     */
    private static final DateTimeFormatter MILLIS = (
        new DateTimeFormatterBuilder().appendInstant(3).toFormatter(Locale.ROOT)
    );

    /**
     * Identifies compact recordings and reserves future format versions.
     */
    private static final String PREFIX = "# diaglog-text/";

    /**
     * First supported compact text format.
     */
    private static final String HEADER = PREFIX + "2 ";

    /**
     * Original compact header, with separate severity and kind columns.
     */
    private static final String LEGACY_HEADER = PREFIX + "1 ";

    /**
     * Reserved token for a missing positional value.
     */
    @PackageAccess(reason = "Readers and writers share the same absence marker.")
    static final String ABSENT = "-";

    /**
     * Requires one configured value for each layout option.
     *
     * @param payloadOrder order of the message and context
     * @param separator delimiter between columns
     * @param quoting quoting policy for text columns
     */
    public DiagTextLayout {
        Objects.requireNonNull(payloadOrder, "payloadOrder");
        Objects.requireNonNull(separator, "separator");
        Objects.requireNonNull(quoting, "quoting");
    }

    /**
     * Returns the message-first layout with spaces and automatic quoting.
     *
     * @return default text layout
     */
    public static DiagTextLayout defaults() {
        return DEFAULT;
    }

    /**
     * Selects where the context appears relative to the message.
     *
     * @param value order of the message and context
     *
     * @return layout with the selected payload order
     */
    public DiagTextLayout withPayloadOrder(final PayloadOrder value) {
        return new DiagTextLayout(value, separator, quoting);
    }

    /**
     * Selects the delimiter between columns.
     *
     * @param value inter-column separator
     *
     * @return layout with the selected separator
     */
    public DiagTextLayout withSeparator(final Separator value) {
        return new DiagTextLayout(payloadOrder, value, quoting);
    }

    /**
     * Selects which text columns need JSON quotes.
     *
     * @param value quoting policy
     *
     * @return layout with the selected quoting
     */
    public DiagTextLayout withQuoting(final Quoting value) {
        return new DiagTextLayout(payloadOrder, separator, value);
    }

    /**
     * Generates the header to place at the beginning of each physical segment of a runtime's recording.
     *
     * @param runtimeId stable identity for this source and run
     *
     * @return header line without its terminating newline
     */
    public String header(final String runtimeId) {
        if (runtimeId.isBlank()) {
            throw new IllegalArgumentException("runtimeId must not be blank");
        }
        return (
            HEADER + (payloadOrder == PayloadOrder.CONTEXT_FIRST ? "context-first" : "message-first")
            + ' ' + (separator == Separator.PIPE ? "pipe" : "space")
            + ' ' + (quoting == Quoting.AUTOMATIC ? "bare" : "quoted") + ' ' + DiagTextToken.quote(runtimeId)
        );
    }

    /**
     * Formats the selected event without retaining it or changing its captured time, context or failure.
     *
     * @param record original typed diagnostic event
     *
     * @return one physical record without a newline
     */
    public String format(final DiagRecord record) {
        return formatWithProvider(record, DiagContext.empty());
    }

    /**
     * Formats a record with optional fields supplied by a provider adapter. A text-valued
     * {@code callSite} field supplies the location when the record has no captured stack frame.
     *
     * @param record original typed diagnostic event
     * @param provider typed provider fields, separate from diagnostic context
     *
     * @return one physical record without a newline
     */
    public String formatWithProvider(final DiagRecord record, final DiagContext provider) {
        Objects.requireNonNull(record, "record");
        final String delimiter = columnDelimiter();
        final boolean bareValues = quoting == Quoting.AUTOMATIC;
        final String site = siteToken(record.callSite(), provider, bareValues);
        final StringBuilder line = (
            new StringBuilder(160)
            .append(MILLIS.format(record.timestamp())).append(delimiter)
            .append(typeToken(record)).append(delimiter)
            .append('#').append(record.sequence()).append(delimiter)
            .append(scopeToken(record)).append(delimiter)
            .append(record.categoryToken().render(bareValues)).append(delimiter)
            .append(site).append(delimiter)
        );
        appendPayload(line, record, DiagScopeTimingFields.addTo(record, provider), delimiter);
        return line.toString();
    }

    /**
     * Formats the original stack coordinate, falling back to the provider's source coordinate.
     *
     * @param callSite captured producer frame, if available
     * @param provider provider fields
     * @param bareValues whether safe text can be written without quotes
     *
     * @return formatted location or the missing value marker
     */
    private static String siteToken(
        @Nullable final StackTraceElement callSite, final DiagContext provider, final boolean bareValues
    ) {
        if (callSite != null) {
            return DiagTextToken.renderValue(callSite.toString(), bareValues);
        }
        final DiagValue source = provider.values().get("callSite");
        return (
            source != null && source.getKind() == DiagValue.Kind.TEXT
            ? DiagTextToken.renderValue(source.toLogString(), bareValues) : ABSENT
        );
    }

    /**
     * Returns the delimiter that applies outside complete text and JSON tokens.
     *
     * @return inter-column separator
     */
    @PackageAccess(
        reason = "The compact reader consumes the separator selected by the recording."
    )
    String columnDelimiter() {
        return separator == Separator.PIPE ? " | " : " ";
    }

    /**
     * Detects a compact DiagLog header, including unknown versions so they can be diagnosed explicitly.
     *
     * @param line first nonblank input line
     *
     * @return whether the line belongs to the compact text format family
     */
    @PackageAccess(
        reason = "The original-file dispatcher recognizes this format family."
    )
    static boolean recognizes(final String line) {
        return line.startsWith(PREFIX);
    }

    /**
     * Strips the version prefix from a supported recording header.
     *
     * @param header recording header
     *
     * @return layout and run metadata
     */
    @PackageAccess(
        reason = "The compact reader uses the writer's version prefix."
    )
    static String headerMetadata(final String header) {
        if (header.startsWith(HEADER) || hasSeparateKind(header)) {
            return header.substring(HEADER.length());
        }
        throw new IllegalArgumentException("unsupported compact DiagLog recording version");
    }

    /**
     * Identifies the original compact profile with separate severity and kind columns.
     *
     * @param header recording header
     *
     * @return whether to read a separate kind column
     */
    @PackageAccess(reason = "The compact reader selects the columns declared by the header.")
    static boolean hasSeparateKind(final String header) {
        return header.startsWith(LEGACY_HEADER);
    }

    /**
     * Serializes the message, event-local context delta and optional failure.
     *
     * @param line destination already holding the fixed columns
     * @param record original event
     * @param provider typed fields supplied by the provider
     * @param separator layout delimiter
     */
    private void appendPayload(
        final StringBuilder line, final DiagRecord record, final DiagContext provider, final String separator
    ) {
        final String body = DiagTextToken.renderValue(record.message(), quoting == Quoting.AUTOMATIC);
        final String context = contextToken(record.contextChange(), provider);
        final Throwable throwable = record.throwable();
        if (payloadOrder == PayloadOrder.CONTEXT_FIRST) {
            line.append(context).append(separator).append(body);
        } else {
            line.append(body);
            if (!ABSENT.equals(context) || throwable != null) {
                line.append(separator).append(context);
            }
        }
        if (throwable != null) {
            line.append(separator).append(DiagEventCodec.writeTextJson(DiagFailure.capture(throwable)));
        }
    }

    /**
     * Writes a typed diagnostic change, retaining the distinction between removals and null values.
     *
     * @param change event-local change
     * @param provider typed provider fields
     *
     * @return JSON object token or the absent marker
     */
    @SuppressWarnings("PMD.UseConcurrentHashMap") // This local map preserves field order during serialization.
    private static String contextToken(final DiagContextChange change, final DiagContext provider) {
        if (change.isEmpty() && provider.values().isEmpty()) {
            return ABSENT;
        }
        final Map<String, Object> fields = new LinkedHashMap<>();
        if (!change.additions().isEmpty()) {
            fields.put("set", change.additions());
        }
        if (!change.removals().isEmpty()) {
            fields.put("remove", change.removals());
        }
        if (!provider.values().isEmpty()) {
            fields.put("provider", provider.values());
        }
        return DiagEventCodec.writeTextJson(fields);
    }

    /**
     * Writes severity for messages and a structural token for every other record. Scope boundaries carry a level
     * suffix when their level differs from the default trace level.
     *
     * @param record original selected record
     *
     * @return stable text token
     */
    private static String typeToken(final DiagRecord record) {
        return switch (record.kind()) {
            case MESSAGE -> record.level().name();
            case SCOPE_OPENED -> boundaryToken("OPEN", record.level());
            case SCOPE_CLOSED -> boundaryToken("CLOSE", record.level());
            case SCOPE_FAILED -> "FAIL";
            case CONTEXT_CHANGED -> "CONTEXT";
            case BUFFER_GAP -> "GAP";
            case AUTOMATIC_ACTIVATION -> "AUTO";
            case EXPLICIT_ACTIVATION -> "ACTIVATE";
        };
    }

    /**
     * Keeps the short token where it already implies the recorded severity.
     *
     * @param kind token identifying the boundary
     * @param level recorded severity
     *
     * @return token retaining both coordinates
     */
    private static String boundaryToken(final String kind, final DiagLevel level) {
        return level == DiagLevel.TRACE ? kind : kind + '/' + level.name();
    }

    /**
     * Identifies the containing scope, while an opening establishes its own coordinate from the sequence column.
     *
     * @param record selected event
     *
     * @return owning opening coordinate or the absent marker
     */
    private static String scopeToken(final DiagRecord record) {
        final long scope = (
            record.kind() == DiagRecordKind.SCOPE_OPENED ? record.outerScopeSequence() : record.scopeSequence()
        );
        return scope == 0 ? ABSENT : "#" + scope;
    }

    /**
     * Relative order of the message and context columns.
     */
    public enum PayloadOrder {
        /**
         * Places the message before context.
         */
        MESSAGE_FIRST,

        /**
         * Places context before the message.
         */
        CONTEXT_FIRST,
    }

    /**
     * Delimiter between complete column values.
     */
    public enum Separator {
        /**
         * Separates columns with a space.
         */
        SPACE,

        /**
         * Separates columns with a pipe surrounded by spaces.
         */
        PIPE,
    }

    /**
     * Policy for quoting text columns.
     */
    public enum Quoting {
        /**
         * Writes unambiguous text tokens bare and quotes other text.
         */
        AUTOMATIC,

        /**
         * Quotes every text value using JSON string syntax.
         */
        ALWAYS,
    }
}
