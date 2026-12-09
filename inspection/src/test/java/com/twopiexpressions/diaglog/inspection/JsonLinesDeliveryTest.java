// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Checks the native wire coordinates against the actual physical order of concurrent writes.
 */
final class JsonLinesDeliveryTest {
    /**
     * Creates the test fixture used by JUnit.
     */
    JsonLinesDeliveryTest() {
    }

    @Test
    void slowMessageRetainsItsOriginalSequenceButReceivesItsPhysicalPosition()
    throws InterruptedException, ExecutionException, TimeoutException, IOException {
        final StringWriter destination = new StringWriter();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        try (
            JsonLinesDiagSink sink = new JsonLinesDiagSink(destination, "runtime", /* closeWriter= */ true);
            ExecutorService writers = Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("test-writer-", 0).factory()
            )
        ) {
            final DiagLogger log = newLogger(sink);
            final Future<?> first = writers.submit(() -> log.infoLazy(() -> {
                entered.countDown();
                awaitRelease(release);
                return "first created";
            }));
            try {
                assertTrue(
                    entered.await(5, TimeUnit.SECONDS), "the first event must be assigned its original sequence"
                );
                writers.submit(() -> log.info("first delivered")).get(5, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
            first.get(5, TimeUnit.SECONDS);
        }
        final List<DiagEvent> rows = new ArrayList<>();
        for (final String line : destination.toString().lines().toList()) {
            rows.add(DiagEventCodec.readJsonLine(line));
        }
        assertEquals(
            List.of(2L, 1L),
            rows.stream().map(DiagEvent::getSequence).toList(),
            "event creation order must survive out-of-order delivery"
        );
        assertEquals(
            List.of(1L, 2L),
            rows.stream().map(DiagEvent::getEmissionSequence).toList(),
            "the recorded physical coordinate must agree with line order"
        );
    }

    @Test
    void unnamedVirtualThreadsKeepTheirIdentityWithoutInventingAName()
    throws InterruptedException, ExecutionException, TimeoutException, IOException {
        final StringWriter destination = new StringWriter();
        final long identifier;
        try (
            JsonLinesDiagSink sink = new JsonLinesDiagSink(destination, "virtual-thread-run", /* closeWriter= */ false);
            ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()
        ) {
            final DiagLogger log = newLogger(sink);
            identifier = executor.submit(() -> {
                log.info("virtual thread event");
                return Thread.currentThread().threadId();
            }).get(5, TimeUnit.SECONDS);
        }
        final DiagEvent event = DiagEventCodec.readJsonLine(destination.toString().stripTrailing());
        assertEquals("", event.getThreadName(), "an unnamed thread has no recorded name");
        assertEquals(identifier, event.getThreadId(), "an unnamed thread still has its exact numeric id");
    }

    @Test
    void honorsWriterOwnershipAndExposesDeliveryIoFailures(@TempDir final Path directory) throws IOException {
        final Path borrowed = directory.resolve("borrowed.jsonl");
        try (BufferedWriter writer = Files.newBufferedWriter(borrowed)) {
            try (JsonLinesDiagSink sink = new JsonLinesDiagSink(
                writer, "borrowed-destination", /* closeWriter= */ false
            )) {
                newLogger(sink).info("first complete line");
            }
            writer.write("caller can still write");
        }
        assertEquals(
            "caller can still write",
            Files.readAllLines(borrowed).getLast(),
            "a caller-owned writer remains open after the sink closes"
        );

        final Path owned = directory.resolve("owned.jsonl");
        try (BufferedWriter writer = Files.newBufferedWriter(owned)) {
            final AtomicReference<Exception> reported = (
                new AtomicReference<>()
            );
            final DiagLogger log;
            try (JsonLinesDiagSink sink = new JsonLinesDiagSink(writer, "owned-destination", /* closeWriter= */ true)) {
                log = DiagLogManager.create(
                    DiagLoggingConfiguration.builder().errorManager((kind, message, error) -> reported.set(error))
                    .build(),

                    sink
                ).logger("test");
                log.info("accepted before close");
            }
            log.info("refused after close");
            assertInstanceOf(UncheckedIOException.class, reported.get(), "the error manager receives the I/O failure");
            assertNotNull(reported.get().getCause(), "the destination's original I/O failure survives");
        }
        assertEquals(1, Files.readAllLines(owned).size(), "there must be no partial line following closure");
    }

    @Test
    void reportsFailureWhenFlushingTheBorrowedWriterAtClose(@TempDir final Path directory) throws IOException {
        final Path file = directory.resolve("closed.jsonl");
        final BufferedWriter borrowed;
        try (BufferedWriter writer = Files.newBufferedWriter(file)) {
            borrowed = writer;
        }
        final UncheckedIOException failure = assertThrows(
            UncheckedIOException.class,
            () -> {
                try (
                    JsonLinesDiagSink sink = new JsonLinesDiagSink(borrowed, "closed-writer", /* closeWriter= */ false)
                ) {
                    assertNotNull(sink, "construction should not touch the borrowed writer");
                }
            }
        );
        assertTrue(
            failure.getMessage().contains("cannot close native DiagLog sink"), "the failure must identify close"
        );
        assertNotNull(failure.getCause(), "retain the original destination failure");
    }

    private DiagLogger newLogger(final JsonLinesDiagSink sink) {
        return DiagLogManager.create(DiagLoggingConfiguration.defaults(), sink).logger(getClass());
    }

    private static void awaitRelease(final CountDownLatch release) {
        try {
            assertTrue(release.await(10, TimeUnit.SECONDS), "the second write must be able to finish independently");
        } catch (final InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError("message preparation interrupted", failure);
        }
    }
}
