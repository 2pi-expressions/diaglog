// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagRecord;
import com.twopiexpressions.diaglog.DiagValue;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Keeps optional runtime timing measurements separate from the inherited diagnostic context.
 */
@PackageAccess(reason = "The recording adapters and inspection profiler share these optional fields.")
final class DiagScopeTimingFields {
    /**
     * Reserved supplementary field with the four scope timing counters.
     */
    private static final String KEY = "scopeTiming";

    /**
     * Keeps the codec stateless.
     */
    private DiagScopeTimingFields() {
    }

    /**
     * Adds optional measurements to the supplementary provider fields.
     *
     * @param record runtime record before serialization
     * @param fields existing supplementary fields
     *
     * @return original values with timing evidence when available
     */
    @PackageAccess(reason = "The JSON Lines and compact text writers use the same measured timing fields.")
    static DiagContext addTo(final DiagRecord record, final DiagContext fields) {
        final DiagRecord.@Nullable ScopeTiming timing = record.scopeTiming();
        return timing == null ? fields : fields.with(
            KEY,
            Map.of(
                "wallNanos",     timing.wallNanos(),
                "selfWallNanos", timing.selfWallNanos(),
                "cpuNanos",      timing.cpuNanos(),
                "selfCpuNanos",  timing.selfCpuNanos()
            )
        );
    }

    /**
     * Reads measured durations preserved by a recording.
     *
     * @param close normalized scope close
     *
     * @return validated wall times with optional CPU samples, or null when wall evidence is absent
     */
    @PackageAccess(reason = "Inspection uses measured wall time and falls back to timestamps when unavailable.")
    static DiagRecord.@Nullable ScopeTiming read(final DiagEvent close) {
        final @Nullable DiagValue recorded = close.getProviderFields().get(KEY);
        if (recorded == null || !(recorded.toNativeValue() instanceof Map<?, ?> values)) {
            return null;
        }
        final long wall = nanos(values, "wallNanos");
        final long selfWall = nanos(values, "selfWallNanos");
        if (wall < 0 || selfWall < 0 || selfWall > wall) {
            return null;
        }
        return new DiagRecord.ScopeTiming(wall, selfWall, nanos(values, "cpuNanos"), nanos(values, "selfCpuNanos"));
    }

    /**
     * Reads a nanosecond value without lossy numeric coercion.
     *
     * @param values recorded timing fields
     * @param name expected field key
     *
     * @return signed nanosecond counter, or minus one when missing or malformed
     */
    private static long nanos(final Map<?, ?> values, final String name) {
        if (!(values.get(name) instanceof DiagValue value) || value.getKind() != DiagValue.Kind.NUMBER) {
            return -1;
        }
        try {
            return Long.parseLong(value.toLogString());
        } catch (final NumberFormatException invalid) {
            return -1;
        }
    }
}
