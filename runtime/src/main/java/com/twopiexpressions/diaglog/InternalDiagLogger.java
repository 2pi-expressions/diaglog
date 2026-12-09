// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Package-owned stateful implementation behind the public {@link DiagLogger} interface.
 */
@PackageAccess(
    reason = "DiagLogging and DiagLogManager create this hidden handle implementation; private nesting would couple "
    + "it to one factory, while protected or public visibility would leak an implementation class into the API."
)
final class InternalDiagLogger implements DiagLogger {
    /**
     * Diagnostic-context key used by object-attributed entry methods.
     */
    private static final String INSTANCE_ID_KEY = "instance.id";

    /**
     * Owning lifecycle and buffering manager resolver.
     */
    private final InternalDiagLogManager manager;

    /**
     * Stable logger category.
     */
    private final DiagTextToken categoryName;

    /**
     * Immutable context added by this handle to records and lifecycle blocks.
     */
    private final DiagContext context;

    /**
     * Creates one category handle for its manager.
     *
     * @param manager owning-manager resolver
     * @param category validated category
     */
    @PackageAccess(
        reason = "DiagLogging and DiagLogManager share construction of this hidden handle; private would prevent the "
        + "two factories, while protected or public access would expose implementation construction."
    )
    InternalDiagLogger(final InternalDiagLogManager manager, final String category) {
        this(manager, new DiagTextToken(category), DiagContext.empty());
    }

    /**
     * Creates one category-and-context handle without performing a logging action.
     *
     * @param manager owning-manager resolver
     * @param category validated category
     * @param context immutable context applied by the handle
     */
    private InternalDiagLogger(
        final InternalDiagLogManager manager,
        final DiagTextToken category,
        final DiagContext context
    ) {
        this.manager = Objects.requireNonNull(manager, "manager");
        this.categoryName = Objects.requireNonNull(category, "category");
        this.context = Objects.requireNonNull(context, "context");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String category() {
        return categoryName.value();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagLogger withContext(final DiagContext additions) {
        return (
            additions.values().isEmpty()
            ? this
            : new InternalDiagLogger(manager, categoryName, context.withAll(additions))
        );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagScope openScope(@Nullable final DiagLevel level, final Supplier<?> name) {
        return manager.openScope(level, context, name);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagScope openScope(@Nullable final DiagLevel level, final String name, final DiagContext additions) {
        return manager.openScope(level, name, context.withAll(additions));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void emit(final DiagLevel level, final Supplier<?> message, @Nullable final Throwable failure) {
        manager.write(categoryName, context, level, message, failure);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void emit(
        final Object instance,
        final DiagLevel level,
        final Supplier<?> message,
        @Nullable final Throwable failure
    ) {
        manager.write(categoryName, contextFor(instance), level, message, failure);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void emit(
        final LoggingObject instance,
        final DiagLevel level,
        final Supplier<?> message,
        @Nullable final Throwable failure
    ) {
        emit((Object) Objects.requireNonNull(instance, "instance"), level, message, failure);
    }

    /**
     * Returns this handle's context plus a captured diagnostic object identifier.
     *
     * @param instance object responsible for the entry
     *
     * @return immutable entry-local context that does not retain the object
     */
    private DiagContext contextFor(final Object instance) {
        final Object required = Objects.requireNonNull(instance, "instance");
        final String instanceId = (
            required instanceof LoggingObject loggingObject
            ? DiagCallbackText.resolve(() -> InternalDiagLogManager.requireText(
                loggingObject.getLoggingInstanceId(), "loggingInstanceId"
            ))
            : Integer.toString(System.identityHashCode(required))
        );
        return context.with(INSTANCE_ID_KEY, InternalDiagLogManager.requireText(instanceId, "loggingInstanceId"));
    }
}
