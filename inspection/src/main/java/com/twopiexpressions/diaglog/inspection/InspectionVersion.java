// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;

/**
 * Reads the build version shared by the inspection commands.
 */
public final class InspectionVersion {

    /**
     * Prevents construction of this utility class.
     */
    private InspectionVersion() {
    }

    /**
     * Reads the version from the packaged build metadata.
     *
     * @return the build version, or {@code development} when running directly from source
     *
     * @throws UncheckedIOException if the version resource cannot be read
     */
    public static String current() {
        final Properties metadata = new Properties();
        try (final InputStream resource = InspectionVersion.class.getResourceAsStream("version.properties")) {
            if (resource != null) {
                metadata.load(resource);
            }
        } catch (final IOException failure) {
            throw new UncheckedIOException("could not read the DiagLog build version", failure);
        }
        return metadata.getProperty("version", "development");
    }
}
