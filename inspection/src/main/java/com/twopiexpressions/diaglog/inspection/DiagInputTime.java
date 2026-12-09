// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Source information for provider layouts that supply only a local timestamp or time of day.
 *
 * @param zone recording zone for timestamps without an explicit offset
 * @param date date for inputs with only a time of day, or null if unknown
 */
public record DiagInputTime(ZoneId zone, @Nullable LocalDate date) {
    /**
     * Requires a recording zone to resolve local timestamps.
     *
     * @param zone recording zone for local timestamps
     * @param date date for undated records, if known
     */
    public DiagInputTime {
        Objects.requireNonNull(zone, "zone");
    }

    /**
     * Interprets a local timestamp using an unambiguous source offset.
     *
     * @param local recorded local date and time
     *
     * @return resolved instant
     */
    @PackageAccess(reason = "The text and JUL readers share the same local-time interpretation.")
    Instant resolveLocal(final LocalDateTime local) {
        final List<ZoneOffset> offsets = zone.getRules().getValidOffsets(local);
        if (offsets.isEmpty() || !offsets.get(0).equals(offsets.get(offsets.size() - 1))) {
            throw new DateTimeException(
                "delivery time is ambiguous or invalid in " + zone
                + ". To resolve it, supply the known recording offset with --input-zone"
            );
        }
        return local.toInstant(offsets.get(0));
    }

    /**
     * Parses an ordinary provider header time with ISO or common Java text separators.
     *
     * @param encoded timestamp taken from the original log
     *
     * @return provider delivery instant
     */
    @PackageAccess(reason = "The plain provider reader resolves the timestamp selected by its header.")
    Instant resolveProvider(final String encoded) {
        return resolveIso(encoded.replace(' ', 'T').replace(',', '.'));
    }

    /**
     * Resolves an ISO timestamp or time of day without changing its separators.
     *
     * @param iso original ISO timestamp
     *
     * @return resolved instant
     */
    @PackageAccess(reason = "Declared timestamp columns distinguish ISO time from Java provider time.")
    Instant resolveIso(final String iso) {
        if (!iso.contains("T")) {
            if (date == null) {
                throw new DateTimeException("time of day has no date. Supply --input-date YYYY-MM-DD");
            }
            return resolveLocal(LocalTime.parse(iso).atDate(date));
        }
        final TemporalAccessor parsed = DateTimeFormatter.ISO_DATE_TIME.parseBest(
            iso, OffsetDateTime::from, LocalDateTime::from
        );
        return (
            parsed instanceof OffsetDateTime withOffset
            ? withOffset.toInstant()
            : resolveLocal(LocalDateTime.from(parsed))
        );
    }
}
