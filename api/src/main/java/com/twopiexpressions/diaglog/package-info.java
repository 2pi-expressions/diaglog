// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

/**
 * Request-scoped diagnostic logging with bounded retained history, delivered through a destination the application
 * chooses.
 *
 * <p>A {@link com.twopiexpressions.diaglog.DiagLogManager} creates immutable category-and-context loggers and
 * explicit {@link com.twopiexpressions.diaglog.DiagScope} lifecycles. Building context with
 * {@link com.twopiexpressions.diaglog.DiagLogger#with(String, Object, Object...)} is inert. A terminal log or
 * scope-opening operation performs the first logging action. Each request can open nested
 * {@link com.twopiexpressions.diaglog.DiagScope} instances and can carry immutable context across a deliberate
 * {@link com.twopiexpressions.diaglog.DiagAttachment}. Low-level records remain lazy and buffered until
 * activation, while configured ordinary levels can pass through immediately. Entry-local object attribution can
 * use an arbitrary object's identity hash or a {@link com.twopiexpressions.diaglog.LoggingObject} identifier
 * without retaining the object or allocating a logger for it. Diagnostic context retains JSON-like typed values;
 * application objects can control an immutable secret-aware representation with
 * {@link com.twopiexpressions.diaglog.Loggable}, or detach a smaller, reference-safe, delivery-independent
 * representation through {@link com.twopiexpressions.diaglog.LoggableSnapshotSource}. Values that expose no state
 * can retain a consistent class/value envelope through {@link com.twopiexpressions.diaglog.TypedLoggable} or
 * {@link com.twopiexpressions.diaglog.ConciseTypedLoggable}. Values that intentionally expose no state
 * can use {@link com.twopiexpressions.diaglog.OmittedLoggable},
 * {@link com.twopiexpressions.diaglog.ConciseOmittedLoggable} or
 * {@link com.twopiexpressions.diaglog.IdentityLoggable} and
 * {@link com.twopiexpressions.diaglog.ConciseIdentityLoggable}. Structured writers accept
 * logical values; the selected output boundary owns its format-specific escaping.</p>
 */
@NullMarked
package com.twopiexpressions.diaglog;

import org.jspecify.annotations.NullMarked;
