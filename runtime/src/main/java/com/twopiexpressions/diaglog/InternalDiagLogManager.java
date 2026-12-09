// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Creates category loggers and manages explicit request/scope lifecycles for one diagnostic policy and sink.
 *
 * <p>The manager is thread-safe. A request is initially bound to its opening thread; a captured
 * {@link DiagContextSnapshot} can deliberately attach the same live request to another thread. Attempting to
 * use a snapshot after request close fails instead of silently logging under stale credentials or coordinates.</p>
 */
@PackageAccess(reason = "Runtime collaborators construct this implementation behind its public contract.")
final class InternalDiagLogManager implements DiagLogManager {
    /**
     * Category shared by initialization records.
     */
    private static final DiagTextToken INITIALIZATION_CATEGORY = new DiagTextToken("diaglog.initialization");

    /**
     * Category shared by scope records.
     */
    private static final DiagTextToken SCOPE_CATEGORY = new DiagTextToken("diaglog.scope");

    /**
     * Category shared by context records.
     */
    private static final DiagTextToken CONTEXT_CATEGORY = new DiagTextToken("diaglog.context");

    /**
     * Category shared by lifecycle records.
     */
    private static final DiagTextToken LIFECYCLE_CATEGORY = new DiagTextToken("diaglog.lifecycle");

    /**
     * Argument label used when validating deferred scope names.
     */
    private static final String NAME_SUBJECT = "name";

    /**
     * Prefix shared by lifecycle-error messages that identify one scope coordinate.
     */
    private static final String SCOPE_PREFIX = "scope ";

    /**
     * Infix shared by lifecycle-error messages for repeated close attempts.
     */
    private static final String CLOSED_AGAIN_INFIX = " was closed again: ";

    /**
     * Marks a binding whose destination failed to save its per-thread context, so that nothing can be restored.
     */
    private static final Object UNSAVED_AMBIENT = new Object();

    /**
     * Reason one innermost scope is being closed.
     */
    private enum ScopeCloseReason {
        /**
         * The matching lifecycle handle requested its own close.
         */
        EXPLICIT,

        /**
         * Closing an outer scope forced repair of malformed nesting.
         */
        IMPLICIT_REPAIR,
    }

    /**
     * Sequence source shared by every request and direct record from this manager.
     */
    private final AtomicLong sequences = new AtomicLong();

    /**
     * Retention and scope capacities shared across every thread on this manager.
     */
    private final RetentionBudget budget = new RetentionBudget();

    /**
     * Settings for unscoped entries and subsequently opened operations.
     */
    private final AtomicReference<Settings> activeSettings = new AtomicReference<>();

    /**
     * Distinguishes this sequence space from other managers and process restarts.
     */
    private final String runtimeIdentity = UUID.randomUUID().toString();

    /**
     * Atomically published pairing of one buffer policy and its selected destination.
     *
     * @param configuration request buffering policy
     * @param sink record destination
     */
    private record Settings(DiagLoggingConfiguration configuration, DiagSink sink) {
    }

    /**
     * Event creation clock; sequence, not wall time, defines order.
     */
    private final Clock clock;

    /**
     * Shared constructor for retention evidence, using this manager's sequence and clock.
     */
    private final BlockHistoryRecords historyRecords;

    /**
     * Current request binding for each participating thread.
     *
     * <p>This is deliberately manager-local: making it static would leak bindings between independently configured
     * managers in the same process.</p>
     */
    @SuppressWarnings("ThreadLocalUsage")
    private final ThreadLocal<Binding> current = new ThreadLocal<>();

    /**
     * Captures manager dependencies.
     *
     * @param configuration immutable logging policy
     * @param sink selected record sink
     * @param clock event-creation clock
     */
    @PackageAccess(reason = "The service provider constructs managers while consumers use the public factory.")
    InternalDiagLogManager(
        final DiagLoggingConfiguration configuration,
        final DiagSink sink,
        final Clock clock
    ) {
        configure(configuration, sink);
        this.clock = Objects.requireNonNull(clock, "clock");
        historyRecords = new BlockHistoryRecords(this::nextSequence, this.clock);
    }

    /**
     * Selects settings for future operations; existing operations retain their sink and buffering policy.
     *
     * @param configuration buffering and threshold policy
     * @param sink selected destination
     */
    @PackageAccess(reason = "The bootstrap configures the existing manager without exposing reconfiguration.")
    void configure(final DiagLoggingConfiguration configuration, final DiagSink sink) {
        activeSettings.set(new Settings(
            Objects.requireNonNull(configuration, "configuration"), Objects.requireNonNull(sink, "sink")
        ));
    }

    /**
     * Delivers configuration notices with process coordinates outside any current operation.
     *
     * @param message startup transition
     * @param sink destination selected by this transition
     */
    @PackageAccess(
        reason = "The bootstrap records startup transitions without assigning them to an application operation."
    )
    void startupWarning(final String message, final DiagSink sink) {
        sink.write(record(
            nextSequence(),
            INITIALIZATION_CATEGORY,
            DiagLevel.WARN,
            DiagRecordKind.MESSAGE,
            0,
            0,
            0,
            DiagContext.empty(),
            DiagContextChange.empty(),
            () -> message,
            null
        ));
    }

    /**
     * Creates a lightweight logger whose category is the class's binary name.
     *
     * @param owner class owning the logger
     *
     * @return category logger bound to this manager
     */
    @Override
    public DiagLogger logger(final Class<?> owner) {
        Objects.requireNonNull(owner, "owner");
        return logger(owner.getName());
    }

    /**
     * Creates a lightweight logger with an explicit category.
     *
     * @param category non-blank logging category
     *
     * @return category logger bound to this manager
     */
    @Override
    public DiagLogger logger(final String category) {
        return new InternalDiagLogger(this, requireText(category, "category"));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagProviderCapture providerCapture() {
        ProviderForwarding.enable();
        return new InternalProviderCapture(this);
    }

    /**
     * Writes one category record under the current request, or directly when no request is bound.
     *
     * @param category logging category
     * @param localContext immutable entry-local context accumulated by the logger
     * @param level event level
     * @param messageSupplier deferred message source
     * @param throwable optional throwable rendered by the sink
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    void write(
        final DiagTextToken category,
        final DiagContext localContext,
        final DiagLevel level,
        final Supplier<?> messageSupplier,
        @Nullable final Throwable throwable
    ) {
        Objects.requireNonNull(localContext, "localContext");
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(messageSupplier, "messageSupplier");
        final Binding binding = current.get();
        if (binding == null) {
            deliver(
                activeSettings.get().sink(),
                List.of(record(
                    nextSequence(),
                    category,
                    level,
                    DiagRecordKind.MESSAGE,
                    0,
                    0,
                    0,
                    localContext,
                    DiagContextChange.adding(localContext),
                    messageSupplier,
                    throwable
                ))
            );
            return;
        }
        final DiagContext effectiveContext = binding.context.withAll(localContext);
        final DiagRecord record = record(
            nextSequence(),
            category,
            level,
            DiagRecordKind.MESSAGE,
            binding.requestSequence,
            binding.scopeSequence,
            currentOuterScope(binding),
            effectiveContext,
            DiagContextChange.adding(localContext),
            messageSupplier,
            throwable
        );
        deliver(binding.state.sink(), binding.state.accept(record));
    }

    /**
     * Supplies a coordinate for an event already selected by a synchronous provider.
     *
     * @param category provider logger category
     * @param level provider event severity
     * @param timestamp original provider event time
     * @param beforeNative delegate for prerequisites, avoiding recursive calls to the provider logger
     * @param message native message renderer
     * @param failure native failure, if present
     *
     * @return event coordinates and context, without rendering the provider event
     */
    @PackageAccess(reason = "The provider SPI shares the manager's live binding and sequence without exposing either.")
    DiagRecord observeProvider(
        final String category,
        final DiagLevel level,
        final Instant timestamp,
        final Consumer<DiagRecord> beforeNative,
        final Supplier<String> message,
        @Nullable final Throwable failure
    ) {
        final Binding binding = current.get();
        final DiagRecord event = new InternalDiagRecord(
            nextSequence(),
            timestamp,
            new DiagTextToken(category),
            level,
            DiagRecordKind.MESSAGE,
            binding == null ? 0 : binding.requestSequence,
            binding == null ? 0 : binding.scopeSequence,
            binding == null ? 0 : currentOuterScope(binding),
            binding == null ? DiagContext.empty() : binding.context,
            DiagContextChange.empty(),
            callSite(binding),
            message,
            failure,
            binding == null ? activeSettings.get().configuration().errorManager() : (
                binding.state.errorManager(binding.scopeSequence)
            )
        );
        if (binding != null) {
            binding.state.observeProvider(event).forEach(beforeNative);
        }
        return event;
    }

    /**
     * Exposes this manager's sequence space to the provider SPI.
     *
     * @return stable identity of this runtime
     */
    @PackageAccess(reason = "The provider SPI stamps native events with the same sequence space as DiagLog events.")
    String runtimeId() {
        return runtimeIdentity;
    }

    /**
     * Opens a named block, sharing the current block's history when one is active.
     *
     * @param level explicit boundary level, or null for the configured policy
     * @param name descriptive name of the block
     * @param context context additions for this block
     *
     * @return block handle
     */
    @Override
    public DiagScope openScope(@Nullable final DiagLevel level, final String name, final DiagContext context) {
        final String checked = requireText(name, NAME_SUBJECT);
        return openScope(level, context, () -> checked);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagScope openScope(@Nullable final DiagLevel level, final Supplier<?> name) {
        return openScope(level, DiagContext.empty(), name);
    }

    /**
     * Opens a block with an immutable context and a deferred name.
     *
     * @param level explicit boundary level, or null for the configured policy
     * @param context context additions accumulated by the logger
     * @param nameSupplier deferred operation or block name
     *
     * @return block handle
     */
    @PackageAccess(reason = "Logger instances use the same opening path as manager-created blocks.")
    DiagScope openScope(
        @Nullable final DiagLevel level, final DiagContext context, final Supplier<?> nameSupplier
    ) {
        final DiagContextChange change = DiagContextChange.adding(Objects.requireNonNull(context, "context"));
        final Supplier<String> name = DiagCallbackText.scopeName(Objects.requireNonNull(nameSupplier, "nameSupplier"));
        final Binding binding = current.get();
        if (binding != null) {
            return openBlock(binding, nextSequence(), level, name, change);
        }

        final long sequence = nextSequence();
        final Settings selected = activeSettings.get();
        final BlockHistory state = new BlockHistory(
            historyRecords, context, selected.configuration(), selected.sink(), budget
        );
        final Binding opened = new Binding(
            state, sequence, DiagContext.empty(), 0, 0, previousAmbient(state, 0)
        );
        current.set(opened);
        boolean acquired = false;
        try {
            final DiagScope block = openBlock(opened, sequence, level, name, change);
            acquired = true;
            return block;
        } finally {
            if (!acquired) abandonBinding(opened);
        }
    }

    /**
     * Opens an inner block on the current binding.
     *
     * @param state expected shared history
     * @param scopeSequence block through which the opening was requested
     * @param level explicit boundary level, or null for the configured policy
     * @param nameSupplier deferred name
     * @param change context change owned by the opening
     *
     * @return inner block handle
     */
    @PackageAccess(reason = "Existing block handles can open inner blocks.")
    DiagScope openNestedScope(
        final BlockHistory state,
        final long scopeSequence,
        @Nullable final DiagLevel level,
        final Supplier<?> nameSupplier,
        final DiagContextChange change
    ) {
        final Binding binding = requireWithin(state, scopeSequence);
        return openBlock(
            binding,
            nextSequence(),
            level,
            DiagCallbackText.scopeName(Objects.requireNonNull(nameSupplier, "nameSupplier")),
            Objects.requireNonNull(change, "change")
        );
    }

    /**
     * Registers an opening and installs its effective context before selecting records for delivery.
     *
     * @param binding current binding
     * @param sequence new block coordinate
     * @param level explicit boundary level, or null for the configured policy
     * @param name deferred block name
     * @param change change owned by this opening
     *
     * @return acquired block handle
     */
    private DiagScope openBlock(
        final Binding binding,
        final long sequence,
        @Nullable final DiagLevel level,
        final Supplier<String> name,
        final DiagContextChange change
    ) {
        final BlockHistory state = binding.state;
        final long outer = binding.scopeSequence;
        final DiagContext inner = change.applyTo(binding.context);
        try {
            state.scopeOpened(sequence, outer, binding.inheritedDepth + binding.scopes.size() + 1);
        } catch (final DiagScopeLimitException refusal) {
            deliver(state.sink(), state.scopeOverflow());
            throw refusal;
        }
        final ScopeFrame frame = new ScopeFrame(sequence, outer, binding.context, name, level);
        binding.scopes.push(frame);
        binding.scopeSequence = sequence;
        binding.context = inner;
        boolean acquired = false;
        try {
            installAmbientContext(binding);
            final DiagRecord opening = record(
                sequence,
                SCOPE_CATEGORY,
                level == null ? DiagLevel.TRACE : level,
                DiagRecordKind.SCOPE_OPENED,
                binding.requestSequence,
                sequence,
                outer,
                inner,
                change,
                () -> DiagScope.OPENING_MESSAGE_PREFIX + requireText(name.get(), NAME_SUBJECT),
                null
            );
            deliver(state.sink(), state.accept(opening, level != null));
            final DiagScope block = new InternalDiagScope(this, state, sequence, name);
            acquired = true;
            return block;
        } finally {
            if (!acquired && outer != 0) {
                try {
                    state.closeScope(sequence, null, null, /* successful= */ false);
                    restoreOuterScope(binding, frame);
                } catch (final IllegalStateException refusal) {
                    // This opening did not return a handle, and an attached worker prevents normal cleanup.
                    abandonBinding(binding);
                }
            }
        }
    }

    /**
     * Reports a scope failure, activating the request according to the configured error threshold.
     *
     * @param state expected request state
     * @param scopeSequence scope-open coordinate
     * @param nameSupplier deferred scope name
     * @param failure failure to render separately
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    void failScope(
        final BlockHistory state,
        final long scopeSequence,
        final Supplier<String> nameSupplier,
        final Throwable failure
    ) {
        final Binding binding = requireTopScope(state, scopeSequence);
        final ScopeFrame frame = binding.scopes.peek();
        if (frame.failed) {
            throw new IllegalStateException("scope failure already reported");
        }
        frame.failed = true;
        final DiagRecord record = record(
            nextSequence(),
            SCOPE_CATEGORY,
            DiagLevel.ERROR,
            DiagRecordKind.SCOPE_FAILED,
            binding.requestSequence,
            scopeSequence,
            frame.outerSequence,
            binding.context,
            DiagContextChange.empty(),
            () -> "scope failed: " + requireText(nameSupplier.get(), NAME_SUBJECT),
            Objects.requireNonNull(failure, "failure")
        );
        deliver(state.sink(), state.accept(record));
    }

    /**
     * Closes the selected scope and restores its outer context.
     *
     * <p>When the selected scope is not innermost, the lifecycle error is delivered first and every inner scope is
     * then implicitly closed and flushed before the selected scope closes. This deterministic repair prevents one
     * malformed close from leaving the thread's context stack corrupted.</p>
     *
     * @param state expected request state
     * @param scopeSequence scope-open coordinate
     * @param nameSupplier deferred scope name
     *
     * @return whether this call retired the requested scope; {@code false} when it had already been retired
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    boolean closeScope(final BlockHistory state, final long scopeSequence, final Supplier<String> nameSupplier) {
        Objects.requireNonNull(nameSupplier, "nameSupplier");
        final Binding binding = current.get();
        if (binding == null || !binding.isFor(state)) {
            if (!state.isScopeActive(scopeSequence)) {
                reportLifecycleErrorDirect(
                    () -> SCOPE_PREFIX + scopeSequence + CLOSED_AGAIN_INFIX
                    + requireText(nameSupplier.get(), NAME_SUBJECT)
                );
                return false;
            }
            reportLifecycleErrorDirect(
                () -> SCOPE_PREFIX + scopeSequence + " was closed from a thread without its diagnostic binding"
            );
            throw new IllegalStateException("current thread is not bound to this diagnostic block");
        }

        final @Nullable ScopeFrame selected = (
            binding.scopes.stream()
            .filter(candidate -> candidate.sequence == scopeSequence)
            .findFirst()
            .orElse(null)
        );
        if (selected == null) {
            if (state.isScopeActive(scopeSequence)) {
                reportLifecycleErrorDirect(() -> SCOPE_PREFIX + scopeSequence + " was closed from another binding");
                throw new IllegalStateException("diagnostic scope belongs to a different binding");
            }
            reportLifecycleError(
                binding,

                () -> SCOPE_PREFIX + scopeSequence + CLOSED_AGAIN_INFIX
                + requireText(nameSupplier.get(), NAME_SUBJECT)
            );
            return false;
        }

        state.beginClose(scopeSequence);
        try {
            if (binding.scopes.peek() != selected) {
                reportLifecycleError(
                    binding, () -> SCOPE_PREFIX + scopeSequence + " was closed before its inner scopes"
                );
                while (binding.scopes.peek() != selected) {
                    closeInnermostScope(binding, ScopeCloseReason.IMPLICIT_REPAIR);
                }
                deliver(state.sink(), state.flush(scopeSequence));
            }
            closeInnermostScope(binding, ScopeCloseReason.EXPLICIT);
        } finally {
            state.endClose(scopeSequence);
        }
        return true;
    }

    /**
     * Records an attempt to close a handle that this handle already closed.
     *
     * @param state request state originally owning the handle
     * @param scopeSequence scope-open coordinate
     * @param nameSupplier deferred scope name
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    void reportRepeatedScopeClose(
        final BlockHistory state,
        final long scopeSequence,
        final Supplier<String> nameSupplier
    ) {
        final Binding binding = current.get();
        if (binding != null && binding.isFor(state)) {
            reportLifecycleError(
                binding,

                () -> SCOPE_PREFIX + scopeSequence + CLOSED_AGAIN_INFIX
                + requireText(nameSupplier.get(), NAME_SUBJECT)
            );
            return;
        }
        reportLifecycleErrorDirect(
            () -> SCOPE_PREFIX + scopeSequence + CLOSED_AGAIN_INFIX
            + requireText(nameSupplier.get(), NAME_SUBJECT)
        );
    }

    /**
     * Applies an explicit change inside the current request or scope and records only that change.
     *
     * @param state expected request state
     * @param expectedScope scope coordinate expected by the calling handle
     * @param change explicit additions, replacements, and removals
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    void changeContext(final BlockHistory state, final long expectedScope, final DiagContextChange change) {
        final Binding binding = requireBinding(state);
        if (binding.scopeSequence != expectedScope) {
            throw new IllegalStateException("context can change only through the innermost active block handle");
        }
        Objects.requireNonNull(change, "change");
        if (change.isEmpty()) {
            return;
        }
        binding.context = change.applyTo(binding.context);
        installAmbientContext(binding);
        final DiagRecord changed = record(
            nextSequence(),
            CONTEXT_CATEGORY,
            DiagLevel.TRACE,
            DiagRecordKind.CONTEXT_CHANGED,
            binding.requestSequence,
            binding.scopeSequence,
            currentOuterScope(binding),
            binding.context,
            change,
            () -> "diagnostic context changed",
            null
        );
        deliver(state.sink(), state.accept(changed));
    }

    /**
     * Captures the current block coordinate and complete context for deliberate later attachment.
     *
     * @param state expected shared history
     * @param scopeSequence block through which capture was requested
     *
     * @return immutable snapshot of the active block
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    DiagContextSnapshot capture(final BlockHistory state, final long scopeSequence) {
        final Binding binding = requireWithin(state, scopeSequence);
        return new InternalDiagContextSnapshot(
            this, state, binding.requestSequence, binding.scopeSequence, binding.context
        );
    }

    /**
     * Attaches a captured live request to a thread that has no current request.
     *
     * @param snapshot captured request context
     *
     * @return attachment lifecycle handle
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    DiagAttachment attach(final InternalDiagContextSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        if (current.get() != null) {
            throw new IllegalStateException("thread already has a diagnostic binding");
        }
        final BlockHistory state = snapshot.state();
        state.attach(snapshot.scopeSequence());
        // The attachment holds from here on. A destination that cannot save or set its per-thread context reports
        // that failure; it neither stops nor undoes the attachment, whose handle the caller needs to detach.
        final Binding binding = new Binding(
            state,
            snapshot.requestSequence(),
            snapshot.context(),
            snapshot.scopeSequence(),
            state.scopeDepth(snapshot.scopeSequence()),
            previousAmbient(state, snapshot.scopeSequence())
        );
        current.set(binding);
        boolean acquired = false;
        try {
            installAmbientContext(binding);
            final DiagAttachment attachment = new InternalDiagAttachment(this, binding, snapshot.scopeSequence());
            acquired = true;
            return attachment;
        } finally {
            if (!acquired) {
                state.detach(snapshot.scopeSequence());
                current.remove();
                restoreAmbient(binding);
            }
        }
    }

    /**
     * Detaches one cross-thread binding after all scopes opened through it have closed.
     *
     * @param binding exact thread binding installed when the attachment was acquired
     * @param retainedScopeSequence captured scope coordinate retained by the attachment, or zero
     */
    @PackageAccess(
        reason = "DiagLog manager, handles, and sinks share lifecycle state; "
        + "outside-package subclasses must not access or alter it."
    )
    void detach(final Binding binding, final long retainedScopeSequence) {
        final BlockHistory state = binding.requireDetachable(current.get());
        try {
            state.detach(retainedScopeSequence);
        } finally {
            current.remove();
            restoreAmbient(binding);
        }
    }

    /**
     * Reads activation for a live block within the binding.
     *
     * @param state expected shared history
     * @param scopeSequence block coordinate
     *
     * @return effective activation
     */
    @PackageAccess(reason = "Every block handle can read its effective activation.")
    boolean activated(final BlockHistory state, final long scopeSequence) {
        requireWithin(state, scopeSequence);
        return state.activated(scopeSequence);
    }

    /**
     * Activates the selected block and its inner blocks.
     *
     * @param state expected shared history
     * @param scopeSequence block coordinate
     */
    @PackageAccess(reason = "Every block handle can activate its own history.")
    void activate(final BlockHistory state, final long scopeSequence) {
        requireWithin(state, scopeSequence);
        deliver(state.sink(), state.activate(scopeSequence));
    }

    /**
     * Delivers history within one block without changing activation.
     *
     * @param state expected shared history
     * @param scopeSequence block coordinate
     */
    @PackageAccess(reason = "Every block handle can flush its own history.")
    void flush(final BlockHistory state, final long scopeSequence) {
        requireWithin(state, scopeSequence);
        deliver(state.sink(), state.flush(scopeSequence));
    }

    /**
     * Discards undelivered details within the block, preserving required structure.
     *
     * @param state expected shared history
     * @param scopeSequence block coordinate
     */
    @PackageAccess(reason = "Every block handle can clear its own history.")
    void clear(final BlockHistory state, final long scopeSequence) {
        requireWithin(state, scopeSequence);
        state.clear(scopeSequence);
    }

    /**
     * Clears the selected block's details and local activation.
     *
     * @param state expected shared history
     * @param scopeSequence block coordinate
     */
    @PackageAccess(reason = "Every block handle can reset its own history.")
    void reset(final BlockHistory state, final long scopeSequence) {
        final Binding binding = requireWithin(state, scopeSequence);
        try {
            state.reset(scopeSequence);
        } catch (final IllegalStateException refusal) {
            reportLifecycleError(binding, () -> "scope reset while nested diagnostic scopes remained open");
            throw refusal;
        }
    }

    /**
     * Removes a failed root binding and releases its retained structures.
     *
     * @param binding failed root binding on this thread
     */
    private void abandonBinding(final Binding binding) {
        binding.state.abandon();
        current.remove();
        restoreAmbient(binding);
    }

    /**
     * Creates one immutable event from already validated lifecycle coordinates.
     *
     * @param sequence process-local ordering coordinate
     * @param category logging category
     * @param level selection and delivery severity
     * @param kind semantic record kind
     * @param requestSequence request block coordinate, or zero
     * @param scopeSequence inner scope coordinate, or zero
     * @param outerScopeSequence outer scope coordinate, or zero
     * @param context complete effective context at event creation
     * @param change explicit context change owned by this record
     * @param messageSupplier deferred message source
     * @param throwable optional separately rendered failure
     *
     * @return immutable unevaluated record
     */
    private DiagRecord record(
        final long sequence,
        final DiagTextToken category,
        final DiagLevel level,
        final DiagRecordKind kind,
        final long requestSequence,
        final long scopeSequence,
        final long outerScopeSequence,
        final DiagContext context,
        final DiagContextChange change,
        final Supplier<?> messageSupplier,
        @Nullable final Throwable throwable
    ) {
        final Binding binding = current.get();
        return new InternalDiagRecord(
            sequence,
            Instant.now(clock),
            category,
            level,
            kind,
            requestSequence,
            scopeSequence,
            outerScopeSequence,
            context,
            change,
            kind == DiagRecordKind.MESSAGE ? callSite(binding) : null,
            messageSupplier,
            throwable,
            errorManager(binding, requestSequence, scopeSequence)
        );
    }

    /**
     * Finds the error manager for a record or binding: that of its block when it belongs to the current binding's
     * request, else the global one.
     *
     * @param binding the calling thread's binding, or {@code null}
     * @param requestSequence the record's request coordinate, or zero outside a request
     * @param blockSequence the record's scope coordinate, or zero for the request
     *
     * @return the error manager in force
     */
    private DiagErrorManager errorManager(
        @Nullable final Binding binding, final long requestSequence, final long blockSequence
    ) {
        return (
            binding == null || requestSequence == 0 || binding.requestSequence != requestSequence
            ? activeSettings.get().configuration().errorManager()
            : binding.state.errorManager(blockSequence)
        );
    }

    /**
     * Names the error manager of a request, or of one of its live scopes.
     *
     * @param state the request
     * @param blockSequence the scope's coordinate, or zero for the request
     * @param manager the block's error manager
     */
    @PackageAccess(reason = "Request and scope handles name their error managers through the manager.")
    void setErrorManager(final BlockHistory state, final long blockSequence, final DiagErrorManager manager) {
        state.setErrorManager(blockSequence, Objects.requireNonNull(manager, "manager"));
    }

    /**
     * Selects the configuration that was in force when the message occurred.
     *
     * @param binding active operation, or null for direct application logging
     *
     * @return optional producer frame
     */
    private @Nullable StackTraceElement callSite(@Nullable final Binding binding) {
        final boolean enabled = (
            binding == null
            ? activeSettings.get().configuration().isCallSiteEnabled()
            : binding.state.isCallSiteEnabled()
        );
        return enabled ? DiagCallSites.capture() : null;
    }

    /**
     * Allocates the next ordering coordinate and detects signed-long exhaustion.
     *
     * @return next positive process-local manager sequence
     */
    private long nextSequence() {
        final long sequence = sequences.incrementAndGet();
        if (sequence <= 0) {
            throw new IllegalStateException("diagnostic sequence exhausted");
        }
        return sequence;
    }

    /**
     * Delivers already selected records without holding the request-state monitor. A destination failure goes to
     * the error manager of the record's block and never reaches the caller.
     *
     * @param sink destination pinned when the request opened
     * @param records selected records in sequence order
     */
    private void deliver(final DiagSink sink, final List<DiagRecord> records) {
        RecordDelivery.deliver(sink, records, activeSettings.get().configuration().errorManager());
    }

    /**
     * Closes the innermost frame, restores its exact outer context, and records whether the close was an implicit
     * repair. The request-state close happens before the thread-local stack changes so a rejected attached-scope
     * close leaves the binding retriable and intact.
     *
     * @param binding current thread binding
     * @param reason why the frame is closing
     */
    private void closeInnermostScope(final Binding binding, final ScopeCloseReason reason) {
        final ScopeFrame frame = Objects.requireNonNull(binding.scopes.peek(), "innermost scope");
        DiagRecord closing = null;
        final @Nullable DiagLevel level = frame.boundaryLevel;
        if (!frame.failed || level != null || binding.state.recordsScopeBoundaries()) {
            closing = record(
                nextSequence(),
                SCOPE_CATEGORY,
                level == null ? DiagLevel.TRACE : level,
                DiagRecordKind.SCOPE_CLOSED,
                binding.requestSequence,
                frame.sequence,
                frame.outerSequence,
                binding.context,
                DiagContextChange.empty(),

                () -> (reason == ScopeCloseReason.IMPLICIT_REPAIR ? "scope closed implicitly: " : "scope closed: ")
                + requireText(frame.nameSupplier.get(), NAME_SUBJECT),

                null
            );
        }
        final List<DiagRecord> selected = binding.state.closeScope(
            frame.sequence, closing, frame, !frame.failed && reason == ScopeCloseReason.EXPLICIT
        );
        if (frame.outerSequence == 0) {
            current.remove();
            restoreAmbient(binding);
        } else {
            restoreOuterScope(binding, frame);
        }
        final ScopeTimers.@Nullable Measurement timing = frame.measurement;
        if (timing != null) {
            timing.publish(frame.nameSupplier);
        }
        deliver(binding.state.sink(), selected);
    }

    /**
     * Restores the thread-local scope and context once the request has retired the current frame.
     *
     * @param binding current thread binding
     * @param frame retired innermost frame containing its saved outer state
     */
    private static void restoreOuterScope(final Binding binding, final ScopeFrame frame) {
        binding.scopes.pop();
        binding.scopeSequence = frame.outerSequence;
        binding.context = frame.outerContext;
        installAmbientContext(binding);
    }

    /**
     * Emits and flushes one lifecycle error under the current request and scope. Flushing is explicit because a
     * caller may configure an activation threshold above {@link DiagLevel#ERROR}; lifecycle misuse must still be
     * externally visible together with its retained structural context.
     *
     * @param binding current request binding
     * @param messageSupplier deferred error description
     */
    private void reportLifecycleError(final Binding binding, final Supplier<String> messageSupplier) {
        final DiagRecord error = record(
            nextSequence(),
            LIFECYCLE_CATEGORY,
            DiagLevel.ERROR,
            DiagRecordKind.MESSAGE,
            binding.requestSequence,
            binding.scopeSequence,
            currentOuterScope(binding),
            binding.context,
            DiagContextChange.empty(),
            messageSupplier,
            null
        );
        deliver(binding.state.sink(), binding.state.accept(error));
        deliver(binding.state.sink(), binding.state.flush());
    }

    /**
     * Emits lifecycle misuse that can no longer be attached to a live request binding.
     *
     * @param messageSupplier deferred error description
     */
    private void reportLifecycleErrorDirect(final Supplier<String> messageSupplier) {
        deliver(
            activeSettings.get().sink(),
            List.of(record(
                nextSequence(),
                LIFECYCLE_CATEGORY,
                DiagLevel.ERROR,
                DiagRecordKind.MESSAGE,
                0,
                0,
                0,
                DiagContext.empty(),
                DiagContextChange.empty(),
                messageSupplier,
                null
            ))
        );
    }

    /**
     * Requires the current thread to be bound to the expected request.
     *
     * @param state expected request state
     *
     * @return current binding
     */
    private Binding requireBinding(final BlockHistory state) {
        final Binding binding = current.get();
        if (binding == null || !binding.isFor(state)) {
            throw new IllegalStateException("current thread is not bound to this diagnostic block");
        }
        return binding;
    }

    /**
     * Resolves a handle to the active block or one of its enclosing blocks.
     *
     * @param state expected shared history
     * @param scopeSequence coordinate named by the handle
     *
     * @return current thread binding
     */
    private Binding requireWithin(final BlockHistory state, final long scopeSequence) {
        final Binding binding = requireBinding(state);
        if (!state.isWithin(binding.scopeSequence, scopeSequence)) {
            throw new IllegalStateException("scope is outside the active diagnostic block");
        }
        return binding;
    }

    /**
     * Requires the expected scope to be the innermost scope opened by this binding.
     *
     * @param state expected request state
     * @param scopeSequence expected innermost scope coordinate
     *
     * @return current binding
     */
    private Binding requireTopScope(final BlockHistory state, final long scopeSequence) {
        final Binding binding = requireBinding(state);
        final ScopeFrame frame = binding.scopes.peek();
        if (frame == null || frame.sequence != scopeSequence) {
            throw new IllegalStateException("diagnostic scopes must close in reverse opening order");
        }
        return binding;
    }

    /**
     * Finds the outer coordinate saved by the innermost scope frame.
     *
     * @param binding current thread binding
     *
     * @return outer coordinate of the current scope, or zero
     */
    private static long currentOuterScope(final Binding binding) {
        final ScopeFrame frame = binding.scopes.peek();
        return frame == null ? binding.state.outerOf(binding.scopeSequence) : frame.outerSequence;
    }

    /**
     * Keeps a destination's per-thread context in step with the binding, at binding and scope transitions, so that
     * events written directly through the destination's logging library carry the current context.
     *
     * @param binding current thread binding
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // A destination failure is reported, never thrown.
    private static void installAmbientContext(final Binding binding) {
        if (!(binding.state.sink() instanceof DiagAmbientContext ambient)) {
            return;
        }
        final LinkedHashMap<String, String> entries = new LinkedHashMap<>();
        binding.context.values().forEach(
            (key, value) -> entries.put(key, DiagProviderCapture.lineText(value.toLogString()))
        );
        entries.put(DiagFields.REQUEST, Long.toString(binding.requestSequence));
        if (binding.scopeSequence != 0) {
            entries.put(DiagFields.SCOPE, Long.toString(binding.scopeSequence));
        }
        final Set<String> previous = Set.copyOf(binding.installedAmbientKeys);
        binding.installedAmbientKeys.clear();
        binding.installedAmbientKeys.addAll(entries.keySet());
        try {
            ambient.replace(previous, entries);
        } catch (final RuntimeException failure) {
            // Either set of keys may now be present, so both are removed when the binding ends.
            binding.installedAmbientKeys.addAll(previous);
            reportContextFailure(
                binding.state.errorManager(binding.scopeSequence),
                "DiagLog could not set its destination's per-thread context",
                failure
            );
        }
    }

    /**
     * Saves the destination's per-thread context before a binding, when the destination keeps one.
     *
     * @param state
     *     request that selected its destination
     *
     * @param blockSequence
     *     coordinate of the block the binding enters, zero for the request, whose error manager hears a failure
     *
     * @return
     *     the saved context; null when the destination keeps none or the thread has none; or {@link #UNSAVED_AMBIENT}
     *     when the destination failed to save it
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // A destination failure is reported, never thrown.
    private static @Nullable Object previousAmbient(final BlockHistory state, final long blockSequence) {
        if (!(state.sink() instanceof DiagAmbientContext ambient)) {
            return null;
        }
        try {
            return ambient.save();
        } catch (final RuntimeException failure) {
            reportContextFailure(
                state.errorManager(
                    blockSequence
                ),
                "DiagLog could not save its destination's per-thread context",
                failure
            );
            return UNSAVED_AMBIENT;
        }
    }

    /**
     * Restores the destination's per-thread context that existed before a root binding or attachment. When that
     * context could not be saved, the entries that this binding set are removed instead.
     *
     * @param binding the ending binding, holding the context saved before it
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // A destination failure is reported, never thrown.
    private static void restoreAmbient(final Binding binding) {
        if (!(binding.state.sink() instanceof DiagAmbientContext ambient)) {
            return;
        }
        try {
            if (binding.previousAmbient == UNSAVED_AMBIENT) {
                ambient.replace(Set.copyOf(binding.installedAmbientKeys), Map.of());
            } else {
                ambient.restore(binding.previousAmbient);
            }
        } catch (final RuntimeException failure) {
            reportContextFailure(
                binding.state.errorManager(binding.scopeSequence),
                "DiagLog could not restore its destination's per-thread context",
                failure
            );
        }
    }

    /**
     * Reports a failure of the destination's per-thread context to the error manager of the binding's block; what
     * the caller asked for is unaffected.
     *
     * @param errors the error manager in force for the binding's block
     * @param message what DiagLog was doing
     * @param failure the destination's failure
     */
    private static void reportContextFailure(
        final DiagErrorManager errors, final String message, final RuntimeException failure
    ) {
        RecordDelivery.reportFailure(errors, DiagErrorManager.Failure.CONTEXT, message, failure);
    }

    /**
     * Validates category and scope names before they enter delayed storage.
     *
     * @param value candidate text
     * @param subject argument description
     *
     * @return validated non-blank text
     */
    @PackageAccess(reason = "The runtime logger and manager validate identifiers with the same rule.")
    static String requireText(final String value, final String subject) {
        final String required = Objects.requireNonNull(value, subject);
        if (required.isBlank()) {
            throw new IllegalArgumentException(subject + " must not be blank");
        }
        return required;
    }
}
