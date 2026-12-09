// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLevel;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.jul.JulDiagLog;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.io.Serial;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.SimpleFormatter;
import java.util.logging.StreamHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Runs the shared provider contract with exactly one provider in this JVM.
 */
@SuppressWarnings("PMD.UnitTestShouldIncludeAssert") // The cross-provider oracle owns all assertions.
final class JulProviderTest {
    /**
     * Selects the only provider before the qualification uses SLF4J.
     */
    @BeforeAll
    static void selectProvider() {
        System.setProperty("slf4j.provider", "org.slf4j.jul.JULServiceProvider");
    }

    /**
     * Constructs the test fixture for JUnit.
     */
    JulProviderTest() {
    }

    /**
     * Uses the native logger and configured appender to verify DiagLog's producer-side behavior.
     */
    @Test
    void preservesContextAndSortCoordinates() {
        ProviderContract.preservesContextAndSortCoordinates(new JulProviderFixture());
    }

    /**
     * Verifies both directions of the provider mapping and the level of directly delivered history.
     */
    @Test
    void preservesConcreteSeverities() {
        ProviderContract.preservesConcreteSeverities(
            new JulProviderFixture(),
            List.of("FINEST", "FINER", "FINE", "CONFIG", "INFO", "WARNING", "SEVERE"),
            List.of(
                DiagLevel.FINEST,
                DiagLevel.TRACE,
                DiagLevel.DEBUG,
                DiagLevel.CONFIG,
                DiagLevel.INFO,
                DiagLevel.WARN,
                DiagLevel.ERROR
            ),
            List.of("FINEST", "FINER", "FINE", "CONFIG", "INFO", "WARNING", "SEVERE", "SEVERE")
        );
    }

    /**
     * Verifies isolation and unique original sequences when native errors interleave.
     *
     * @throws InterruptedException when the waiting test thread is interrupted
     * @throws ExecutionException when any worker fails
     * @throws TimeoutException when a worker fails to finish
     */
    @Test
    void isolatesConcurrentRequests() throws InterruptedException, ExecutionException, TimeoutException {
        ProviderContract.isolatesConcurrentRequests(new JulProviderFixture());
    }

    /**
     * Checks the producer-thread boundary and the requirement to use a configured layout instead of serialization.
     *
     * @throws IOException if the object stream cannot be initialized
     */
    @Test
    void preservesNativeFormattingAndRefusesSerializationAndOffThreadDelivery() throws IOException {
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), _ -> { /* Only provider delivery is exercised. */ }
        );
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final Handler destination = new StreamHandler(bytes, new SimpleFormatter());
        final List<LogRecord> enriched = new ArrayList<>();
        destination.setLevel(Level.INFO);
        destination.setFilter(record -> {
            if (!JulDiagLog.fields(record).isEmpty()) enriched.add(record);
            return true;
        });
        final Handler wrapper = JulDiagLog.wrap(manager.providerCapture(), destination);
        wrapper.publish(null);
        wrapper.setLevel(Level.WARNING);
        wrapper.publish(new LogRecord(Level.INFO, "filtered by wrapper"));
        wrapper.setLevel(Level.ALL);
        final LogRecord original = new LogRecord(Level.WARNING, "processed {0}");
        original.setParameters(new Object[] { "invoice" });
        assertEquals(Map.of(), JulDiagLog.fields(original), "plain provider events have no DiagLog fields");
        wrapper.publish(new LogRecord(Level.FINE, "filtered work"));
        wrapper.publish(original);

        final LogRecord moved = new LogRecord(Level.WARNING, "would lose producer context");
        moved.setLongThreadID(Thread.currentThread().threadId() + 1);
        assertThrows(IllegalStateException.class, () -> wrapper.publish(moved), "enrichment requires the producer");
        wrapper.flush();
        assertEquals(1, enriched.size(), "null and records refused by either filter must stay out of the formatter");
        assertTrue(
            bytes.toString(StandardCharsets.UTF_8).contains("processed invoice"),
            "the underlying JUL formatter must still receive native arguments"
        );
        try (ObjectOutputStream stream = new ObjectOutputStream(new ByteArrayOutputStream())) {
            assertThrows(
                InvalidObjectException.class,
                () -> stream.writeObject(enriched.getFirst()),
                "enriched data must be emitted through an explicit formatter, never Java serialization"
            );
        }

        wrapper.close();
        destination.publish(new LogRecord(Level.WARNING, "caller still owns destination"));
        destination.close();
        assertTrue(
            bytes.toString(StandardCharsets.UTF_8).contains("caller still owns destination"),
            "closing the wrapper may flush the caller's handler but may not close it"
        );
    }

    /**
     * A stream naming the enriched provider record must be rejected even though this library never writes one.
     * @throws IOException when the test cannot construct the stream
     */
    @Test
    void refusesAnIncomingEnrichedRecord() throws IOException {
        final DiagLogManager manager = DiagLogManager.create(
            DiagLoggingConfiguration.defaults(), _ -> { /* Only provider delivery is exercised. */ }
        );
        final Handler destination = new StreamHandler(new ByteArrayOutputStream(), new SimpleFormatter());
        final List<LogRecord> enriched = new ArrayList<>();
        destination.setFilter(event -> {
            if (!JulDiagLog.fields(event).isEmpty()) enriched.add(event);
            return true;
        });
        final Handler wrapper = JulDiagLog.wrap(manager.providerCapture(), destination);
        try {
            wrapper.publish(new LogRecord(Level.WARNING, "source of the runtime descriptor"));
            final ObjectStreamClass descriptor = ObjectStreamClass.lookup(enriched.getFirst().getClass());
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream stream = new ObjectOutputStream(bytes) {
                @Override
                protected void writeClassDescriptor(final ObjectStreamClass original) throws IOException {
                    // The surrogate contributes only the serializable base record and an empty subclass.
                    super.writeClassDescriptor(original.forClass() == IncomingRecord.class ? descriptor : original);
                }
            }) {
                stream.writeObject(new IncomingRecord());
            }
            try (ObjectInputStream stream = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                final InvalidObjectException failure = assertThrows(
                    InvalidObjectException.class, stream::readObject, "the enriched record must reject incoming streams"
                );
                assertTrue(
                    failure.getMessage().contains("cannot be deserialized"), "the enriched record guard must refuse it"
                );
            }
        } finally {
            wrapper.close();
            destination.close();
        }
    }

    /**
     * Supplies the stream layout of a serializable JUL subclass without constructing or copying enriched state.
     */
    private static final class IncomingRecord extends LogRecord {
        /**
         * Version of the test-only surrogate layout.
         */
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Creates a neutral JUL record for the input guard test.
         */
        private IncomingRecord() {
            super(Level.INFO, "inbound record");
        }

        /**
         * Matches the custom-data flag on the runtime descriptor while writing an empty subclass.
         * @param stream serialization driver
         *
         * @throws IOException if test data cannot be written
         */
        @Serial
        private void writeObject(final ObjectOutputStream stream) throws IOException {
            stream.defaultWriteObject();
        }
    }

    /**
     * Uses the actual provider to check both kinds of producer coordinates.
     */
    @Test
    void capturesCallSites() {
        ProviderContract.capturesCallSites(new JulProviderFixture());
    }
}
