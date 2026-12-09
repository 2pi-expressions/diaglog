// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import com.google.errorprone.annotations.CheckReturnValue;
import java.time.Duration;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Immutable thresholds and memory bounds used for every outer block opened by one log manager.
 */
public final class DiagLoggingConfiguration {
    /**
     * Default maximum number of retained non-structural records.
     */
    private static final int DEFAULT_MAX_BUFFERED_RECORDS = 1_024;

    /**
     * Default maximum number of retained scope boundary records.
     */
    private static final int DEFAULT_MAX_STRUCTURAL_RECORDS = 512;

    /**
     * Default total retained records and depth for one producer thread.
     */
    private static final DiagBufferLimits DEFAULT_THREAD_LIMITS = DiagBufferLimits.of(1_536, Duration.ZERO, 256);

    /**
     * Default shared record and scope bounds, across all requests and their producer threads.
     */
    private static final DiagBufferLimits DEFAULT_GLOBAL_LIMITS = DiagBufferLimits.of(65_536, Duration.ZERO, 8_192);

    /**
     * Bounds applied to pending records and depth per producer thread.
     */
    private final DiagBufferLimits threadBounds;

    /**
     * Bounds shared by the entire manager.
     */
    private final DiagBufferLimits managerBounds;

    /**
     * Maximum retained ordinary record count.
     */
    private final int maxBufferedRecords;

    /**
     * Maximum retained structural record count before mandatory activation.
     */
    private final int maxStructuralRecords;

    /**
     * Minimum severity delivered immediately before activation.
     */
    private final DiagLevelCriteria immediateThreshold;

    /**
     * Minimum severity that activates the outer block.
     */
    private final DiagLevelCriteria activationThreshold;

    /**
     * Minimum buffered severity delivered when an unactivated outer block closes.
     */
    private final DiagLevelCriteria closePassthroughThreshold;

    /**
     * Ordinary-buffer overflow behavior.
     */
    private final BufferOverflowPolicy overflowPolicy;

    /**
     * Enables optional stack walking on the producer thread.
     */
    private final boolean callSiteEnabled;

    /**
     * Receives destination failures for blocks that name no error manager of their own.
     */
    private final DiagErrorManager destinationErrors;

    /**
     * Whether severity activation stays within the triggering branch.
     */
    private final boolean branchActivation;

    /**
     * Whether normal completion discards pending detail in the nested branch.
     */
    private final boolean pruneSuccessfulNestedHistory;

    /**
     * Whether to publish openings and actual closes regardless of deferred message history.
     */
    private final boolean recordEveryScopeBoundary;

    /**
     * Optional cumulative collector for completed scope timings.
     */
    private final @Nullable DiagScopeProfiler scopeProfiler;

    /**
     * Captures validated builder state.
     *
     * @param builder mutable source of configuration values
     */
    private DiagLoggingConfiguration(final Builder builder) {
        threadBounds = builder.threadBounds;
        branchActivation = builder.branchActivation;
        pruneSuccessfulNestedHistory = builder.pruneSuccessfulNestedHistory;
        recordEveryScopeBoundary = builder.recordEveryScopeBoundary;
        scopeProfiler = builder.scopeProfiler;
        managerBounds = builder.managerBounds;
        maxBufferedRecords = requirePositive(builder.maxBufferedRecords, "maxBufferedRecords");
        maxStructuralRecords = requirePositive(builder.maxStructuralRecords, "maxStructuralRecords");
        immediateThreshold = Objects.requireNonNull(builder.immediateThreshold, "immediateThreshold");
        activationThreshold = Objects.requireNonNull(builder.activationThreshold, "activationThreshold");
        closePassthroughThreshold = Objects.requireNonNull(
            builder.closePassthroughThreshold, "closePassthroughThreshold"
        );
        overflowPolicy = Objects.requireNonNull(builder.overflowPolicy, "overflowPolicy");
        callSiteEnabled = builder.callSiteEnabled;
        final DiagErrorManager chosen = builder.destinationErrors;
        destinationErrors = chosen == null ? DiagErrorManager.reportingFirstFailure() : chosen;
    }

    /**
     * Creates a builder initialized with the documented production defaults.
     *
     * @return mutable configuration builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the default configuration.
     *
     * @return immutable default configuration
     */
    public static DiagLoggingConfiguration defaults() {
        return builder().build();
    }

    /**
     * Returns limits for records produced by one thread and for nesting on each thread.
     *
     * @return per-thread retention and depth policy
     */
    public DiagBufferLimits perThreadLimits() {
        return threadBounds;
    }

    /**
     * Returns shared limits across all producer threads and operations on the manager.
     *
     * @return global retention and scope policy
     */
    public DiagBufferLimits globalLimits() {
        return managerBounds;
    }

    /**
     * Returns the bound applied only to evictable ordinary records.
     *
     * @return maximum retained non-structural record count
     */
    public int maxBufferedRecords() {
        return maxBufferedRecords;
    }

    /**
     * Returns the topology-record bound whose exhaustion forces activation rather than eviction.
     *
     * @return maximum retained structural record count
     */
    public int maxStructuralRecords() {
        return maxStructuralRecords;
    }

    /**
     * Returns the threshold that bypasses retention without activating the outer block.
     *
     * @return minimum severity delivered immediately before activation
     */
    public DiagLevelCriteria immediateThreshold() {
        return immediateThreshold;
    }

    /**
     * Returns the threshold that flushes history and makes later records pass through.
     *
     * @return minimum severity that activates the outer block
     */
    public DiagLevelCriteria activationThreshold() {
        return activationThreshold;
    }

    /**
     * Returns the threshold applied to buffered records when an unactivated outer block ends.
     *
     * @return minimum buffered severity delivered when an unactivated outer block closes
     */
    public DiagLevelCriteria closePassthroughThreshold() {
        return closePassthroughThreshold;
    }

    /**
     * Returns the response to ordinary-record capacity exhaustion.
     *
     * @return ordinary-buffer overflow behavior
     */
    public BufferOverflowPolicy overflowPolicy() {
        return overflowPolicy;
    }

    /**
     * Indicates whether message records may report their producer call site.
     *
     * @return whether to walk the current stack for message events
     */
    public boolean isCallSiteEnabled() {
        return callSiteEnabled;
    }

    /**
     * Returns the global error manager, which receives the destination's failures for every block that names no
     * error manager of its own. Unless the builder named one, it reports the first failure on the standard error
     * stream, as {@link DiagErrorManager#reportingFirstFailure()} does.
     *
     * @return the global error manager
     */
    public DiagErrorManager errorManager() {
        return destinationErrors;
    }

    /**
     * Reports whether a severity trigger activates only its nested branch.
     *
     * @return whether nested activation is selected
     */
    public boolean activatesCurrentBranch() {
        return branchActivation;
    }

    /**
     * Reports whether completed successful nested history can be discarded.
     *
     * @return whether to discard ordinary pending records at a successful nested close
     */
    public boolean discardsSuccessfulNestedHistory() {
        return pruneSuccessfulNestedHistory;
    }

    /**
     * Reports whether normal selection includes every scope opening and actual close.
     *
     * @return whether boundary recording is enabled
     */
    public boolean recordsScopeBoundaries() {
        return recordEveryScopeBoundary;
    }

    /**
     * Returns the optional in-process profiler.
     *
     * @return configured collector, or null when profiling is off
     */
    public @Nullable DiagScopeProfiler profiler() {
        return scopeProfiler;
    }

    /**
     * Rejects zero and negative bounds because they would make structural guarantees impossible.
     *
     * @param value proposed bound
     * @param subject setting name
     *
     * @return validated positive bound
     */
    @CheckReturnValue
    private static int requirePositive(final int value, final String subject) {
        if (value <= 0) {
            throw new IllegalArgumentException(subject + " must be positive");
        }
        return value;
    }

    /**
     * Mutable construction source for {@link DiagLoggingConfiguration}.
     */
    public static final class Builder {
        /**
         * Thread limits under construction.
         */
        private DiagBufferLimits threadBounds = DEFAULT_THREAD_LIMITS;

        /**
         * Manager limits under construction.
         */
        private DiagBufferLimits managerBounds = DEFAULT_GLOBAL_LIMITS;

        /**
         * Maximum retained non-structural record count under construction.
         */
        private int maxBufferedRecords = DEFAULT_MAX_BUFFERED_RECORDS;

        /**
         * Maximum retained structural record count under construction.
         */
        private int maxStructuralRecords = DEFAULT_MAX_STRUCTURAL_RECORDS;

        /**
         * Immediate threshold under construction.
         */
        private DiagLevelCriteria immediateThreshold = DiagLevelCriteria.INFO;

        /**
         * Activation threshold under construction.
         */
        private DiagLevelCriteria activationThreshold = DiagLevelCriteria.ERROR;

        /**
         * Close-passthrough threshold under construction.
         */
        private DiagLevelCriteria closePassthroughThreshold = DiagLevelCriteria.WARN;

        /**
         * Overflow policy under construction.
         */
        private BufferOverflowPolicy overflowPolicy = BufferOverflowPolicy.DROP_OLDEST;

        /**
         * Disabled by default to keep stack inspection off the ordinary logging path.
         */
        private boolean callSiteEnabled;

        /**
         * Global error manager under construction, or {@code null} for a new default one.
         */
        private @Nullable DiagErrorManager destinationErrors;

        /**
         * Whether threshold activation selects the triggering branch.
         */
        private boolean branchActivation;

        /**
         * Whether to discard pending ordinary detail after a successful nested close.
         */
        private boolean pruneSuccessfulNestedHistory;

        /**
         * Whether to deliver all scope boundaries.
         */
        private boolean recordEveryScopeBoundary;

        /**
         * Optional cumulative scope profiler.
         */
        private @Nullable DiagScopeProfiler scopeProfiler;

        /**
         * Prevents construction outside the enclosing configuration factory.
         */
        private Builder() {
        }

        /**
         * Sets the count, retention time and scope depth limits applied to each producer thread.
         *
         * @param value per-thread bounds
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder perThreadLimits(final DiagBufferLimits value) {
            threadBounds = Objects.requireNonNull(value, "perThreadLimits");
            return this;
        }

        /**
         * Sets shared count, retention time and simultaneous scope limits for the manager.
         *
         * @param value global bounds
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder globalLimits(final DiagBufferLimits value) {
            managerBounds = Objects.requireNonNull(value, "globalLimits");
            return this;
        }

        /**
         * Sets the retained non-structural record bound.
         *
         * @param value positive maximum record count
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder maxBufferedRecords(final int value) {
            maxBufferedRecords = value;
            return this;
        }

        /**
         * Sets the retained structural record bound; exceeding it always activates delivery.
         *
         * @param value positive maximum structural record count
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder maxStructuralRecords(final int value) {
            maxStructuralRecords = value;
            return this;
        }

        /**
         * Sets the minimum level delivered immediately even while low-level history remains buffered.
         *
         * @param value immediate-delivery criterion, including {@link DiagLevelCriteria#OFF}
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder immediateThreshold(final DiagLevelCriteria value) {
            immediateThreshold = Objects.requireNonNull(value, "value");
            return this;
        }

        /**
         * Sets the minimum level that flushes retained history and leaves the outer block activated.
         *
         * @param value activation criterion, including {@link DiagLevelCriteria#OFF}
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder activationThreshold(final DiagLevelCriteria value) {
            activationThreshold = Objects.requireNonNull(value, "value");
            return this;
        }

        /**
         * Selects the triggering nested branch and its enclosing history on severity activation.
         *
         * @param enabled use branch-local severity activation
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder activateCurrentBranch(final boolean enabled) {
            branchActivation = enabled;
            return this;
        }

        /**
         * Discards undelivered ordinary history when an unactivated nested scope closes without a failure report.
         *
         * @param enabled discard pending ordinary records for successful nested scopes
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder discardSuccessfulNestedHistory(final boolean enabled) {
            pruneSuccessfulNestedHistory = enabled;
            return this;
        }

        /**
         * Delivers scope openings and actual closes, including closes following a failure report.
         *
         * @param enabled record all scope boundaries
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder recordScopeBoundaries(final boolean enabled) {
            recordEveryScopeBoundary = enabled;
            return this;
        }

        /**
         * Collects timings for completed scopes, including scopes whose logs are discarded.
         *
         * @param value cumulative collector
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder profiler(final DiagScopeProfiler value) {
            scopeProfiler = Objects.requireNonNull(value, "profiler");
            return this;
        }

        /**
         * Sets the buffered level delivered when the outer block closes without activation.
         *
         * @param value close-passthrough criterion, including {@link DiagLevelCriteria#OFF}
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder closePassthroughThreshold(final DiagLevelCriteria value) {
            closePassthroughThreshold = Objects.requireNonNull(value, "value");
            return this;
        }

        /**
         * Sets ordinary-buffer overflow behavior.
         *
         * @param value overflow policy
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder overflowPolicy(final BufferOverflowPolicy value) {
            overflowPolicy = Objects.requireNonNull(value, "value");
            return this;
        }

        /**
         * Enables call-site capture when the VM can report an application frame on the producer thread.
         *
         * @param enabled whether to capture the call site for message events
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder captureCallSite(final boolean enabled) {
            callSiteEnabled = enabled;
            return this;
        }

        /**
         * Sets the global error manager, which receives the destination's failures for every block that names no
         * error manager of its own.
         *
         * @param value the global error manager
         *
         * @return this builder
         */
        @CanIgnoreReturnValue
        public Builder errorManager(final DiagErrorManager value) {
            destinationErrors = Objects.requireNonNull(value, "errorManager");
            return this;
        }

        /**
         * Creates an immutable validated configuration.
         *
         * @return immutable configuration
         */
        public DiagLoggingConfiguration build() {
            return new DiagLoggingConfiguration(this);
        }
    }
}
