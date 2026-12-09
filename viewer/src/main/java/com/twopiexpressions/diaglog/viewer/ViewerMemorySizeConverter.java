// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.viewer;

import com.twopiexpressions.diaglog.inspection.MemoryQuantity;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import picocli.CommandLine.ITypeConverter;

/**
 * Adapts the shared inspection memory-quantity parser to picocli.
 */
@PackageAccess(
    reason = "The desktop launcher and window share typed launcher inputs; "
    + "outside-package subclasses must not extend that internal UI."
)
final class ViewerMemorySizeConverter implements ITypeConverter<Long> {
    /**
     * Creates a stateless converter for picocli.
     */
    @PackageAccess(
        reason = "The desktop launcher and window share typed launcher inputs; "
        + "outside-package subclasses must not extend that internal UI."
    )
    ViewerMemorySizeConverter() {
        // Stateless.
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Long convert(final String value) {
        return MemoryQuantity.parseBytes(value);
    }
}
