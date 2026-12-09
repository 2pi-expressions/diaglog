// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

/**
 * A prepared scope around a call to a Java functional interface. Each invocation opens a fresh scope, calls the
 * callback once on the calling thread and closes the scope even when the callback throws. Exceptions propagate
 * as they do when a body is enclosed in an ordinary try-with-resources block.
 *
 * @see DiagScopes
 */
@FunctionalInterface
public interface DiagLogged extends
    DiagLoggedSuppliers,
    DiagLoggedFunctions,
    DiagLoggedObjectConversions,
    DiagLoggedPrimitiveConversions,
    DiagLoggedConsumers,
    DiagLoggedPredicates,
    DiagLoggedOperators
{
}
