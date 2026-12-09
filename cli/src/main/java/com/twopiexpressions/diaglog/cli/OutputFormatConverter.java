// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.cli;

import com.twopiexpressions.diaglog.inspection.DiagRenderer;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import picocli.CommandLine.ITypeConverter;

/**
 * Maps concise CLI format spellings to shared renderer families.
 */
@PackageAccess(
    reason = "DiagLog subcommands share command wiring; "
    + "outside-package subclasses must not extend this internal command model."
)
final class OutputFormatConverter implements ITypeConverter<DiagRenderer.Format> {
    /**
     * Creates a stateless converter for picocli.
     */
    @PackageAccess(
        reason = "DiagLog subcommands share command wiring; "
        + "outside-package subclasses must not extend this internal command model."
    )
    OutputFormatConverter() {
        // Stateless.
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DiagRenderer.Format convert(final String value) {
        return switch (value) {
            case "jsonl", "native" -> DiagRenderer.Format.JSON_LINES;
            case "json" -> DiagRenderer.Format.JSON;
            case "yaml" -> DiagRenderer.Format.YAML;
            case "markdown", "md" -> DiagRenderer.Format.MARKDOWN;
            default -> throw new IllegalArgumentException("unknown format " + value);
        };
    }
}
