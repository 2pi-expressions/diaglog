// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagContextChange;
import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagRecordKind;
import com.twopiexpressions.diaglog.DiagValue;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Versioned normalized event shared by every DiagLog inspection tool.
 *
 * <p>Original occurrence coordinates remain distinct from physical emission and input coordinates. The latter
 * explain where an event was found; they never replace the event time and process-local sequence that determine
 * its position.</p>
 */
@JsonIgnoreProperties("effectiveContext")
public final class DiagEvent {
    /**
     * Current normalized-event format.
     */
    public static final int CURRENT_FORMAT = 1;

    /**
     * Normalized-event contract version used to select the compatible codec.
     */
    private final int formatVersion;

    /**
     * Input stream or file in which an inspection reader encountered this event.
     */
    private final String source;

    /**
     * One-based line within {@link #source}, or zero before ingestion.
     */
    private final long sourceLine;

    /**
     * Identity of the process/runtime that assigned occurrence coordinates.
     */
    private final String runtimeId;

    /**
     * Time at which the event occurred rather than when a provider eventually wrote it.
     */
    private final Instant timestamp;

    /**
     * Runtime-local occurrence order assigned when the event happened.
     */
    private final long sequence;

    /**
     * Runtime-local order in which selected records reached the structured sink.
     */
    private final long emissionSequence;

    /**
     * Logging category that originated the event.
     */
    private final String category;

    /**
     * Semantic severity selected by the originating logging call.
     */
    private final DiagLevel level;

    /**
     * Ordinary-message or structural-lifecycle classification.
     */
    private final DiagRecordKind kind;

    /**
     * Identifier of the thread on which the event originally occurred.
     */
    private final long threadId;

    /**
     * Name of the thread on which the event originally occurred.
     */
    private final String threadName;

    /**
     * Opening-event sequence of the containing request, or zero outside a request.
     */
    private final long requestSequence;

    /**
     * Opening-event sequence of the containing scope, or zero outside a scope.
     */
    private final long scopeSequence;

    /**
     * Opening-event sequence of the immediately outer scope, or zero at its structural root.
     */
    private final long outerScopeSequence;

    /**
     * Context keys introduced or replaced by this lifecycle transition.
     */
    private final Map<String, DiagValue> contextAdditions;

    /**
     * Context keys restored to absence by this lifecycle transition.
     */
    private final List<String> contextRemovals;

    /**
     * Original deferred message template when retained by the source integration.
     */
    private final @Nullable String messageTemplate;

    /**
     * Rendered human-facing message retained by the normalized format.
     */
    private final String message;

    /**
     * Structured failure tree retained separately from message text.
     */
    private final @Nullable DiagFailure failure;

    /**
     * Optional producer stack coordinate rendered with the VM's source or module information.
     */
    private final @Nullable String callSite;

    /**
     * Typed supplementary fields observed by the provider adapter.
     */
    private final Map<String, DiagValue> providerFields;

    /**
     * Evidence available for interpreting coordinates and context.
     */
    private final DiagEventBasis basis;

    /**
     * Creates one fully normalized immutable event.
     *
     * @param formatVersion normalized-event format version
     * @param source source stream name, or an empty string before ingestion
     * @param sourceLine one-based source line, or zero before ingestion
     * @param runtimeId process/runtime identity
     * @param timestamp original event time
     * @param sequence process-local original-event sequence
     * @param emissionSequence process-local physical-emission sequence
     * @param category logger category
     * @param level semantic level
     * @param kind structural or ordinary event kind
     * @param threadId original event-thread identifier
     * @param threadName original event-thread name, possibly empty
     * @param requestSequence request-open sequence, or zero
     * @param scopeSequence owning scope-open sequence, or zero
     * @param outerScopeSequence immediately outer scope-open sequence, or zero
     * @param contextAdditions context values added or replaced by this event
     * @param contextRemovals context keys removed by this event
     * @param messageTemplate optional unevaluated template
     * @param message rendered message
     * @param failure optional structured failure
     */
    @SuppressWarnings({ "PMD.ExcessiveParameterList", "TooManyParameters" })
    public DiagEvent(
        final int formatVersion,
        final String source,
        final long sourceLine,
        final String runtimeId,
        final Instant timestamp,
        final long sequence,
        final long emissionSequence,
        final String category,
        final DiagLevel level,
        final DiagRecordKind kind,
        final long threadId,
        final String threadName,
        final long requestSequence,
        final long scopeSequence,
        final long outerScopeSequence,
        final Map<String, ?> contextAdditions,
        final List<String> contextRemovals,
        @Nullable final String messageTemplate,
        final String message,
        @Nullable final DiagFailure failure
    ) {
        this(
            formatVersion,
            source,
            sourceLine,
            runtimeId,
            timestamp,
            sequence,
            emissionSequence,
            category,
            level,
            kind,
            threadId,
            threadName,
            requestSequence,
            scopeSequence,
            outerScopeSequence,
            contextAdditions,
            contextRemovals,
            messageTemplate,
            message,
            failure,
            DiagEventBasis.NATIVE,
            null,
            null
        );
    }

    /**
     * Rehydrates native and provider observations. Older native records omit the basis.
     *
     * @param formatVersion normalized-event format version
     * @param source source stream or file path
     * @param sourceLine one-based source line, or zero before ingestion
     * @param runtimeId process identity or file-local ordering group according to the basis
     * @param timestamp occurrence time, or delivery time for {@link DiagEventBasis#JUL_DELIVERY}
     * @param sequence original sequence, or source position for {@link DiagEventBasis#JUL_DELIVERY}
     * @param emissionSequence physical emission sequence or source position
     * @param category recorded logger or JUL source class
     * @param level recorded diagnostic severity
     * @param kind recorded structural or ordinary-event classification
     * @param threadId original thread identifier, or zero when unavailable in JUL
     * @param threadName original thread name, possibly empty or unavailable
     * @param requestSequence request opening coordinate, or zero if absent or unavailable
     * @param scopeSequence scope opening coordinate, or zero if absent or unavailable
     * @param outerScopeSequence outer scope opening coordinate, or zero if absent or unavailable
     * @param contextAdditions typed additions and replacements, available in native recordings
     * @param contextRemovals typed removals, available in native recordings
     * @param messageTemplate original template if recorded
     * @param message rendered message, including JUL continuation text
     * @param failure structured failure if recorded
     * @param basis source evidence, or null for a native recording without an explicit basis
     * @param callSite optional original producer stack coordinate
     * @param providerFields optional fields specific to the delivery provider
     */
    @PackageAccess(reason = "The JUL reader and event codec create evidence-qualified observations within inspection.")
    @JsonCreator
    @SuppressWarnings("PMD.ExcessiveParameterList")
    DiagEvent(
        @JsonProperty(required = true) final int formatVersion,
        @JsonProperty(required = true) final String source,
        @JsonProperty(required = true) final long sourceLine,
        @JsonProperty(required = true) final String runtimeId,
        @JsonProperty(required = true) final Instant timestamp,
        @JsonProperty(required = true) final long sequence,
        @JsonProperty(required = true) final long emissionSequence,
        @JsonProperty(required = true) final String category,
        @JsonProperty(required = true) final DiagLevel level,
        @JsonProperty(required = true) final DiagRecordKind kind,
        @JsonProperty(required = true) final long threadId,
        @JsonProperty(required = true) final String threadName,
        @JsonProperty(required = true) final long requestSequence,
        @JsonProperty(required = true) final long scopeSequence,
        @JsonProperty(required = true) final long outerScopeSequence,
        @JsonProperty(required = true) final Map<String, ?> contextAdditions,
        @JsonProperty(required = true) final List<String> contextRemovals,
        @JsonProperty(required = true) @Nullable final String messageTemplate,
        @JsonProperty(required = true) final String message,
        @JsonProperty(required = true) @Nullable final DiagFailure failure,
        @Nullable final DiagEventBasis basis,
        @JsonProperty("callSite") @Nullable final String callSite,
        @JsonProperty("providerFields") @Nullable final Map<String, ?> providerFields
    ) {
        if (formatVersion != CURRENT_FORMAT) {
            throw new IllegalArgumentException("unsupported DiagLog event format " + formatVersion);
        }
        this.basis = basis == null ? DiagEventBasis.NATIVE : basis;
        validateCoordinates(sourceLine, sequence, emissionSequence, threadId, this.basis);
        this.formatVersion = formatVersion;
        this.source = Objects.requireNonNull(source, "source");
        this.sourceLine = sourceLine;
        this.runtimeId = requireText(runtimeId, "runtimeId");
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp");
        this.sequence = sequence;
        this.emissionSequence = emissionSequence;
        this.category = (
            this.basis == DiagEventBasis.PROVIDER_DELIVERY || this.basis == DiagEventBasis.LAYOUT_TEXT
            ? Objects.requireNonNull(category, "category")
            : requireText(category, "category")
        );
        this.level = Objects.requireNonNull(level, "level");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.threadId = threadId;
        this.threadName = Objects.requireNonNull(threadName, "threadName");
        requireNonnegative(requestSequence, "requestSequence");
        requireNonnegative(scopeSequence, "scopeSequence");
        requireNonnegative(outerScopeSequence, "outerScopeSequence");
        this.requestSequence = requestSequence;
        this.scopeSequence = scopeSequence;
        this.outerScopeSequence = outerScopeSequence;
        this.contextAdditions = DiagContext.copyOf(contextAdditions).values();
        this.contextRemovals = List.copyOf(contextRemovals);
        this.messageTemplate = messageTemplate;
        this.message = Objects.requireNonNull(message, "message");
        this.failure = failure;
        this.callSite = callSite;
        this.providerFields = providerFields == null ? Map.of() : DiagContext.copyOf(providerFields).values();
    }

    /**
     * Normalizes a native record at its sink boundary.
     *
     * @param record native record
     * @param runtimeId process/runtime identity
     * @param emissionSequence physical-emission coordinate
     *
     * @return normalized event without an input-source coordinate
     */
    public static DiagEvent from(
        final DiagRecord record,
        final String runtimeId,
        final long emissionSequence
    ) {
        Objects.requireNonNull(record, "record");
        final Throwable throwable = record.throwable();
        return fromPrepared(
            record,
            runtimeId,
            emissionSequence,
            record.message(),
            throwable == null ? null : DiagFailure.capture(throwable)
        );
    }

    /**
     * Adds the physical coordinate after preparing the message and failure outside the sink lock.
     *
     * @param record native record
     * @param runtimeId process/runtime identity
     * @param emissionSequence physical-emission coordinate
     * @param message prepared message
     * @param failure captured throwable, or {@code null} when the record has none
     *
     * @return normalized event without an input-source coordinate
     */
    @PackageAccess(reason = "The JSON Lines sink assigns delivery order only after application callbacks finish.")
    static DiagEvent fromPrepared(
        final DiagRecord record,
        final String runtimeId,
        final long emissionSequence,
        final String message,
        @Nullable final DiagFailure failure
    ) {
        final DiagContextChange change = record.contextChange();
        final StackTraceElement location = record.callSite();
        return new DiagEvent(
            CURRENT_FORMAT,
            "",
            0,
            runtimeId,
            record.timestamp(),
            record.sequence(),
            emissionSequence,
            record.category(),
            record.level(),
            record.kind(),
            record.threadId(),
            record.threadName(),
            record.requestSequence(),
            record.scopeSequence(),
            record.outerScopeSequence(),
            change.additions(),
            List.copyOf(change.removals()),
            null,
            message,
            failure,
            DiagEventBasis.NATIVE,
            location == null ? null : location.toString(),
            DiagScopeTimingFields.addTo(record, DiagContext.empty()).values()
        );
    }

    /**
     * Adds the source coordinate at which a reader found this event.
     *
     * @param source source path or stream name
     * @param sourceLine one-based source line
     *
     * @return equivalent event with source provenance
     */
    public DiagEvent atSource(final String source, final long sourceLine) {
        return new DiagEvent(
            formatVersion, source, sourceLine, runtimeId, timestamp, sequence, emissionSequence, category, level,
            kind, threadId, threadName, requestSequence, scopeSequence, outerScopeSequence, contextAdditions,
            contextRemovals, messageTemplate, message, failure, basis, callSite, providerFields
        );
    }

    /**
     * Returns the normalized-event format version.
     *
     * @return normalized-event format version
     */
    public int getFormatVersion() { return formatVersion; }

    /**
     * Returns the source stream name.
     *
     * @return source stream name, or empty before ingestion
     */
    public String getSource() { return source; }

    /**
     * Returns the source-line coordinate.
     *
     * @return one-based source line, or zero before ingestion
     */
    public long getSourceLine() { return sourceLine; }

    /**
     * Returns the process/runtime identity.
     *
     * @return process/runtime identity
     */
    public String getRuntimeId() { return runtimeId; }

    /**
     * Returns the recorded occurrence time when available, or the recorded delivery time.
     *
     * @return timestamp used for filtering and ordering
     */
    public Instant getTimestamp() { return timestamp; }

    /**
     * Returns the process-local occurrence sequence.
     *
     * @return process-local occurrence sequence
     */
    public long getSequence() { return sequence; }

    /**
     * Returns the process-local physical-emission sequence.
     *
     * @return process-local physical-emission sequence
     */
    public long getEmissionSequence() { return emissionSequence; }

    /**
     * Returns the logger category.
     *
     * @return logger category, or an empty string when the provider layout omits it
     */
    public String getCategory() { return category; }

    /**
     * Returns the semantic level.
     *
     * @return semantic level
     */
    public DiagLevel getLevel() { return level; }

    /**
     * Returns the event kind.
     *
     * @return structural or ordinary event kind
     */
    public DiagRecordKind getKind() { return kind; }

    /**
     * Returns the original thread identifier.
     *
     * @return original thread identifier
     */
    public long getThreadId() { return threadId; }

    /**
     * Returns the original thread name.
     *
     * @return original thread name
     */
    public String getThreadName() { return threadName; }

    /**
     * Returns the request coordinate.
     *
     * @return request-open sequence, or zero
     */
    public long getRequestSequence() { return requestSequence; }

    /**
     * Returns the owning scope coordinate.
     *
     * @return owning scope-open sequence, or zero
     */
    public long getScopeSequence() { return scopeSequence; }

    /**
     * Returns the immediately outer scope coordinate.
     *
     * @return immediately outer scope-open sequence, or zero
     */
    public long getOuterScopeSequence() { return outerScopeSequence; }

    /**
     * Returns the context additions and replacements.
     *
     * @return immutable context additions and replacements
     */
    @SuppressFBWarnings(
        value = "EI_EXPOSE_REP",

        justification = "Construction freezes an insertion-ordered unmodifiable map whose DiagValue elements are "
        + "immutable; returning that owned view preserves order without exposing mutable representation."
    )
    public Map<String, DiagValue> getContextAdditions() { return contextAdditions; }

    /**
     * Returns the context removals.
     *
     * @return immutable context removals
     */
    public List<String> getContextRemovals() { return contextRemovals; }

    /**
     * Returns the optional original message template.
     *
     * @return optional original message template
     */
    public @Nullable String getMessageTemplate() { return messageTemplate; }

    /**
     * Returns the rendered message.
     *
     * @return rendered message
     */
    public String getMessage() { return message; }

    /**
     * Returns the optional structured failure.
     *
     * @return optional structured failure
     */
    public @Nullable DiagFailure getFailure() { return failure; }

    /**
     * Returns the captured stack location or the source coordinate supplied by the provider.
     *
     * @return formatted stack coordinate, or null when the recording did not contain one
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public @Nullable String getCallSite() {
        return callSite;
    }

    /**
     * Returns provider fields separately from application diagnostic context.
     *
     * @return immutable typed provider fields
     */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public Map<String, DiagValue> getProviderFields() {
        return providerFields;
    }

    /**
     * Returns what the original recording establishes about the event.
     *
     * @return native evidence or the applicable JUL observation basis
     */
    public DiagEventBasis getBasis() { return basis; }

    /**
     * Checks mandatory ordering coordinates and reserves thread zero for provider records.
     *
     * @param sourceLine one-based source line, or zero before ingestion
     * @param sequence recorded or file-local event sequence
     * @param emissionSequence recorded or file-local delivery sequence
     * @param threadId original thread, or zero when it is unavailable
     * @param basis evidence available in the input profile
     */
    private static void validateCoordinates(
        final long sourceLine,
        final long sequence,
        final long emissionSequence,
        final long threadId,
        final DiagEventBasis basis
    ) {
        if (
            sourceLine < 0 || sequence <= 0 || emissionSequence <= 0
            || threadId < 0 || (basis == DiagEventBasis.NATIVE && threadId == 0)
        ) {
            throw new IllegalArgumentException("line and coordinates are outside their valid ranges");
        }
    }

    /**
     * Checks one nonnegative structural coordinate.
     *
     * @param value candidate coordinate
     * @param subject coordinate name
     */
    private static void requireNonnegative(final long value, final String subject) {
        if (value < 0) {
            throw new IllegalArgumentException(subject + " must not be negative");
        }
    }

    /**
     * Checks required descriptive text.
     *
     * @param value candidate text
     * @param subject argument name
     *
     * @return validated text
     */
    private static String requireText(final String value, final String subject) {
        final String required = Objects.requireNonNull(value, subject);
        if (required.isBlank()) {
            throw new IllegalArgumentException(subject + " must not be blank");
        }
        return required;
    }
}
