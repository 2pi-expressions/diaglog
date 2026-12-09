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
 * Provider-independent destination for a compact DiagLog recording.
 */
public final class TextDiagSink implements DiagSink, AutoCloseable {
    /**
     * Writer for the current physical segment, guarded by the lock.
     */
    private final Writer writer;

    /**
     * Immutable layout selected at initialization.
     */
    private final DiagTextLayout layout;

    /**
     * Header shared by every segment of this runtime and layout.
     */
    private final String header;

    /**
     * Whether to close the downstream writer.
     */
    private final boolean closeWriter;

    /**
     * Serializes complete writes and closing.
     */
    private final ReentrantLock lock = new ReentrantLock();

    /**
     * Whether the current physical segment needs its header.
     */
    private boolean needsHeader = true;

    /**
     * Creates a sink for one physical segment of a runtime. Use the same runtime identity for its rotations.
     *
     * @param writer destination for a fresh physical segment
     * @param runtimeId stable identity for this source and run
     * @param layout shared text layout
     * @param closeWriter whether closing the sink closes its writer
     */
    public TextDiagSink(
        final Writer writer, final String runtimeId, final DiagTextLayout layout, final boolean closeWriter
    ) {
        this.writer = Objects.requireNonNull(writer, "writer");
        this.layout = Objects.requireNonNull(layout, "layout");
        this.header = layout.header(runtimeId) + '\n';
        this.closeWriter = closeWriter;
    }

    /**
     * Appends an event and flushes it for crash visibility.
     *
     * @param record original event selected by the runtime
     */
    @Override
    public void write(final DiagRecord record) {
        final String line = layout.format(record);
        lock.lock();
        try {
            if (needsHeader) {
                writer.write(header);
                needsHeader = false;
            }
            writer.write(line);
            writer.write('\n');
            writer.flush();
        } catch (final IOException failure) {
            throw new UncheckedIOException("cannot write compact DiagLog event", failure);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Flushes and optionally closes the underlying writer.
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
            throw new UncheckedIOException("cannot close compact DiagLog sink", failure);
        } finally {
            lock.unlock();
        }
    }
}
