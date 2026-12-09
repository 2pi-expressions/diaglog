// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.event.KeyValuePair;

/**
 * Displays only the occurrence instant that DiagLog attaches to an SLF4J event.
 */
public final class OccurrenceConverter extends ClassicConverter {
    /**
     * Allows Logback to instantiate the converter from its configuration.
     */
    public OccurrenceConverter() {
        super();
    }

    /**
     * Looks up DiagLog's structured key-value pair.
     *
     * @param event the event passed to the configured layout
     *
     * @return the occurrence timestamp, or the missing-value marker
     */
    @Override
    public String convert(final ILoggingEvent event) {
        final @Nullable List<KeyValuePair> fields = event.getKeyValuePairs();
        if (fields != null) {
            for (final KeyValuePair field : fields) {
                if ("diaglog.timestamp".equals(field.key) && field.value instanceof Instant occurrence) {
                    return occurrence.toString();
                }
            }
        }
        return "-";
    }
}
