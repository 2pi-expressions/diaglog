// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagSink;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe native JSON Lines sink for lossless inspection-tool input.
 */
public final class JsonLinesDiagSink implements DiagSink, AutoCloseable {
    /**
     * Destination writer.
     */
    private final Writer writer;

    /**
     * Stable runtime identity.
     */
    private final String runtimeId;

    /**
     * Physical delivery coordinate guarded by {@link #lock}.
     */
    private long emissionSequence;

    /**
     * Whether closing this sink closes its destination.
     */
    private final boolean closeWriter;

    /**
     * Private monitor preserving whole-line writes and close ordering.
     */
    private final ReentrantLock lock = new ReentrantLock();

    /**
     * Creates a sink over a caller-owned writer.
     *
     * @param writer destination
     * @param runtimeId stable process/runtime identity
     * @param closeWriter whether {@link #close()} closes the destination
     */
    public JsonLinesDiagSink(final Writer writer, final String runtimeId, final boolean closeWriter) {
        this.writer = Objects.requireNonNull(writer, "writer");
        this.runtimeId = Objects.requireNonNull(runtimeId, "runtimeId");
        this.closeWriter = closeWriter;
    }

    /**
     * Writes one structurally complete line and flushes it for crash visibility.
     *
     * @param record record delivered by DiagLog
     */
    @Override
    public void write(final DiagRecord record) {
        final String message = record.message();
        final Throwable throwable = record.throwable();
        final DiagFailure failure = throwable == null ? null : DiagFailure.capture(throwable);
        lock.lock();
        try {
            emissionSequence++;
            final DiagEvent event = DiagEvent.fromPrepared(record, runtimeId, emissionSequence, message, failure);
            writer.write(DiagEventCodec.writeJsonLine(event));
            writer.write('\n');
            writer.flush();
        } catch (final IOException writeFailure) {
            throw new UncheckedIOException("cannot write native DiagLog event", writeFailure);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Flushes and optionally closes the destination.
     */
    @Override
    public void close() {
        lock.lock();
        try {
            if (closeWriter) {
                writer.close();
            } else {
                writer.flush();
            }
        } catch (final IOException failure) {
            throw new UncheckedIOException("cannot close native DiagLog sink", failure);
        } finally {
            lock.unlock();
        }
    }
}
