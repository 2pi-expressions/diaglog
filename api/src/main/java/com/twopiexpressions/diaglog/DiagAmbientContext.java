// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A destination's per-thread context, which code writing directly through the same logging library also sees.
 *
 * <p>Some logging libraries keep context per thread, such as a mapped diagnostic context, and add it to every event
 * they write, including events that never pass through DiagLog. A {@link DiagSink} that also implements this
 * interface lets DiagLog keep that context in step with the current request and scope: DiagLog saves it when an
 * operation starts on a thread, replaces its own entries whenever the scope changes, and restores it when the
 * operation leaves the thread.</p>
 */
public interface DiagAmbientContext {
    /**
     * Saves the thread's context before an operation starts on it.
     *
     * @return the saved context, which only {@link #restore} interprets, or {@code null} when the thread has none
     */
    @Nullable Object save();

    /**
     * Replaces DiagLog's entries in the thread's context, leaving every other entry as it is.
     *
     * @param previous the names of the entries that DiagLog set before, which are removed first
     * @param entries the entries to set now: the effective context values and the request and scope coordinates
     */
    void replace(Set<String> previous, Map<String, String> entries);

    /**
     * Restores the context saved when the operation started on this thread.
     *
     * @param saved what {@link #save} returned
     */
    void restore(@Nullable Object saved);
}
