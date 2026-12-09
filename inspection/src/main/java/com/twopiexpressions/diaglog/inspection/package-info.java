// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

/**
 * Normalized DiagLog event ingestion, bounded ordering, querying, context replay, and rendering.
 *
 * <p>The package is shared by the command-line and graphical inspection tools. It deliberately retains source
 * coordinates and structural gaps so that an attractive rendering cannot accidentally claim more fidelity than
 * its inputs provide.</p>
 */
@org.jspecify.annotations.NullMarked
package com.twopiexpressions.diaglog.inspection;
