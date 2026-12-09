// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import com.twopiexpressions.diaglog.inspection.MemoryQuantity;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import picocli.CommandLine.ITypeConverter;

/**
 * Parses positive byte quantities with optional binary-unit suffixes.
 */
@PackageAccess(
    reason = "DiagLog subcommands share command wiring; "
    + "outside-package subclasses must not extend this internal command model."
)
final class MemorySizeConverter implements ITypeConverter<Long> {
    /**
     * Creates a stateless converter for picocli.
     */
    @PackageAccess(
        reason = "DiagLog subcommands share command wiring; "
        + "outside-package subclasses must not extend this internal command model."
    )
    MemorySizeConverter() {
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
