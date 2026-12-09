// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagValue;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;

/**
 * Estimates retained decoded event storage without building a rendered copy.
 */
@PackageAccess(reason = "DiagReorderer owns all use of this internal resource estimate.")
final class DiagEventSize {
    /**
     * Keeps the estimate stateless and shared.
     */
    private DiagEventSize() {
        throw new AssertionError("no instances");
    }

    /**
     * Estimates retained memory conservatively from variable-sized event content.
     *
     * @param event event to estimate
     *
     * @return positive approximate retained bytes
     */
    @PackageAccess(reason = "DiagReorderer charges buffered records without serializing them.")
    static long estimate(final DiagEvent event) {
        long bytes = (
            512L + textBytes(event.getSource()) + textBytes(event.getRuntimeId()) + textBytes(event.getCategory())
            + textBytes(event.getThreadName()) + textBytes(event.getMessage()) + textBytes(event.getMessageTemplate())
            + textBytes(event.getCallSite()) + failureBytes(event.getFailure())
            + fieldBytes(event.getContextAdditions()) + fieldBytes(event.getProviderFields())
        );
        for (final String removal : event.getContextRemovals()) {
            bytes += 8L + textBytes(removal);
        }
        return bytes;
    }

    /**
     * Estimates one map of typed fields.
     *
     * @param fields event-local diagnostic or provider fields
     *
     * @return estimated bytes for entries and their contents
     */
    private static long fieldBytes(final Map<String, DiagValue> fields) {
        long bytes = 0L;
        for (final Map.Entry<String, DiagValue> field : fields.entrySet()) {
            bytes += 64L + textBytes(field.getKey()) + valueBytes(field.getValue());
        }
        return bytes;
    }

    /**
     * Estimates retained scalar and container storage without formatting a diagnostic value.
     *
     * @param value retained immutable diagnostic value
     *
     * @return estimated bytes including nested children
     */
    private static long valueBytes(final DiagValue value) {
        final Object nativeValue = value.toNativeValue();
        long bytes = 64L;
        if (nativeValue instanceof String text) {
            bytes += textBytes(text);
        } else if (nativeValue instanceof List<?> items) {
            for (final Object item : items) {
                bytes += 8L + valueBytes((DiagValue) item);
            }
        } else if (nativeValue instanceof Map<?, ?> object) {
            for (final Map.Entry<?, ?> field : object.entrySet()) {
                bytes += 64L + textBytes((String) field.getKey()) + valueBytes((DiagValue) field.getValue());
            }
        } else if (nativeValue instanceof BigInteger integer) {
            bytes += 32L + (integer.bitLength() + 7L) / 8L;
        } else if (nativeValue instanceof BigDecimal decimal) {
            bytes += 64L + (decimal.unscaledValue().bitLength() + 7L) / 8L;
        }
        return bytes;
    }

    /**
     * Includes rendered frames, causal failures and suppressed failures in the reorder estimate.
     *
     * @param failure optional retained structured failure
     *
     * @return estimated bytes including the failure tree
     */
    private static long failureBytes(final @org.jspecify.annotations.Nullable DiagFailure failure) {
        if (failure == null) {
            return 0L;
        }
        long bytes = 128L + textBytes(failure.getType()) + textBytes(failure.getMessage());
        for (final String frame : failure.getStack()) {
            bytes += 8L + textBytes(frame);
        }
        bytes += failureBytes(failure.getCause());
        for (final DiagFailure suppressed : failure.getSuppressed()) {
            bytes += 8L + failureBytes(suppressed);
        }
        return bytes;
    }

    /**
     * Charges string and backing-array storage, allowing for two bytes per character.
     *
     * @param value optional retained text
     *
     * @return estimated bytes
     */
    @PackageAccess(reason = "DiagReorderer also charges retained runtime identifiers outside the event queue.")
    static long textBytes(final @org.jspecify.annotations.Nullable String value) {
        return value == null ? 0L : 48L + 2L * value.length();
    }
}
