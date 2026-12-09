// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.List;

/**
 * Fields and boundaries expected on one physical line of an event.
 *
 * @param columns ordered typed fields
 * @param separators boundary after each field except the last
 */
@PackageAccess(reason = "Declared input groups fields by line so EOL boundaries preserve provenance.")
record LayoutLine(List<LayoutColumn> columns, List<LayoutSeparator> separators) {
}
