// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.qualification;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import org.tinylog.core.LogEntry;
import org.tinylog.core.LogEntryValue;
import org.tinylog.writers.Writer;

/**
 * Test-only configuration entry point instantiated by TinyLog's normal writer loading.
 */
public final class TinylogTestWriter implements Writer {
    /**
     * The currently installed capture wrapper in this isolated JVM.
     */
    private static final AtomicReference<Writer> ACTIVE = new AtomicReference<>();

    /**
     * Accepts TinyLog's configuration constructor contract.
     *
     * @param properties writer properties from TinyLog
     */
    public TinylogTestWriter(final Map<String, String> properties) {
        Objects.requireNonNull(properties, "properties");
    }

    /**
     * Redirects this test writer to the current contract fixture.
     *
     * @param writer wrapped destination installed for the test
     */
    @PackageAccess(reason = "The test fixture configures this provider-loaded writer before emitting events.")
    static void install(final Writer writer) {
        ACTIVE.set(writer);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Collection<LogEntryValue> getRequiredLogEntryValues() {
        return current().getRequiredLogEntryValues();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void write(final LogEntry entry) throws Exception {
        current().write(entry);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void flush() throws Exception {
        current().flush();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() throws Exception {
        current().close();
    }

    /**
     * Supplies the current writer while TinyLog holds its configured instance.
     *
     * @return active destination
     */
    private static Writer current() {
        return Objects.requireNonNull(ACTIVE.get(), "TinyLog test writer");
    }
}
