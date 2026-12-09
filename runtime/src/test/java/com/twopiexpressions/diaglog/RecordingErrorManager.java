// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * An error manager that records the destination failures it receives, for tests to assert on.
 */
final class RecordingErrorManager implements DiagErrorManager {
    /**
     * Failures received so far, in order.
     */
    private final List<Exception> received = new CopyOnWriteArrayList<>();

    /**
     * Kinds of the failures received so far, in order.
     */
    private final List<Failure> receivedKinds = new CopyOnWriteArrayList<>();

    /**
     * Creates a manager that has received nothing.
     */
    RecordingErrorManager() {
    }

    @Override
    public void error(final Failure kind, final String message, final Exception failure) {
        receivedKinds.add(kind);
        received.add(failure);
    }

    /**
     * Returns the failures received so far.
     *
     * @return the failures, in the order received
     */
    List<Exception> failures() {
        return List.copyOf(received);
    }

    /**
     * Returns the kinds of the failures received so far.
     *
     * @return the kinds, in the order received
     */
    List<Failure> kinds() {
        return List.copyOf(receivedKinds);
    }
}
