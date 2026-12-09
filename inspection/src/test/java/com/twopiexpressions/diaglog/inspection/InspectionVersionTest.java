// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Exercises the real version reader with alternate distribution resources.
 */
final class InspectionVersionTest {
    /**
     * Creates the test fixture for JUnit.
     */
    InspectionVersionTest() {
    }

    /**
     * A direct source run has no generated build metadata.
     *
     * @throws ReflectiveOperationException when the test cannot call the isolated reader
     * @throws IOException when the separate loader cannot close
     */
    @Test
    void reportsDevelopmentWhenTheBuildResourceIsAbsent() throws ReflectiveOperationException, IOException {
        try (MetadataClassLoader loader = new MetadataClassLoader(null)) {
            assertEquals(
                "development",
                loader.loadClass(InspectionVersion.class.getName()).getMethod("current").invoke(null),
                "direct runs without a generated resource should identify the development build"
            );
        }
    }

    /**
     * Broken packaged metadata surfaces an I/O failure to the caller.
     *
     * @throws IOException when closing the fixture fails
     */
    @Test
    void reportsUnreadableBuildMetadata() throws IOException {
        try (
            InputStream unreadable = new InputStream() {
                @Override
                public int read() throws IOException {
                    throw new IOException("unreadable version fixture");
                }

                @Override
                public int read(final byte[] target, final int offset, final int length) throws IOException {
                    return read();
                }
            };
            MetadataClassLoader loader = new MetadataClassLoader(unreadable)
        ) {
            final InvocationTargetException failure = assertThrows(
                InvocationTargetException.class,
                () -> loader.loadClass(InspectionVersion.class.getName()).getMethod("current").invoke(null),
                "the version request should surface an unreadable resource"
            );
            assertInstanceOf(
                UncheckedIOException.class, failure.getCause(), "the caller should receive the I/O failure"
            );
        }
    }

    /**
     * Loads the production class in isolation and presents a controlled metadata resource.
     */
    private static final class MetadataClassLoader extends URLClassLoader {
        /**
         * Version resource visible to the isolated reader.
         */
        private final @Nullable InputStream metadata;

        /**
         * Creates an isolated reader over the compiled inspection classes.
         *
         * @param metadata version resource returned to the reader
         */
        private MetadataClassLoader(final @Nullable InputStream metadata) {
            super(new URL[] { InspectionVersion.class.getProtectionDomain().getCodeSource().getLocation() }, null);
            this.metadata = metadata;
        }

        /**
         * Returns the resource presented by this fixture.
         */
        @Override
        public @Nullable InputStream getResourceAsStream(final String name) {
            return metadata;
        }
    }
}
