// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package example.diaglog.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLogger;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecord;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Exercises generated-class naming patterns on a real producing stack.
 */
final class GeneratedFrameTest {
    /**
     * Creates the fixture for JUnit.
     */
    GeneratedFrameTest() {
    }

    @Test
    void skipsGeneratedFrames() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(
            DiagLoggingConfiguration.builder().captureCallSite(true).build(), records::add
        ).logger(getClass());
        $EnhancerBy.emit(log);
        $FastClassBy.emit(log);
        ByteBuddy$Proxy.emit(log);
        assertEquals(3, records.size(), "each kind of generated frame must deliver an event");
        for (final DiagRecord record : records) {
            final StackTraceElement origin = record.callSite();
            assertNotNull(origin, "the application caller must remain available");
            assertEquals(getClass().getName(), origin.getClassName(), "the producer must be outside the proxy");
            assertEquals("skipsGeneratedFrames", origin.getMethodName(), "each proxy must be skipped");
        }
    }

    /**
     * Supplies CGLIB's enhancer naming marker.
     */
    @SuppressWarnings("PMD.AvoidDollarSigns") // The binary class name is the input under test.
    private static final class $EnhancerBy {
        /**
         * Namespace for the generated frame.
         */
        private $EnhancerBy() {
        }

        private static void emit(final DiagLogger log) {
            log.info("enhancer");
        }
    }

    /**
     * Supplies CGLIB's fast-class naming marker.
     */
    @SuppressWarnings("PMD.AvoidDollarSigns") // The binary class name is the input under test.
    private static final class $FastClassBy {
        /**
         * Namespace for the generated frame.
         */
        private $FastClassBy() {
        }

        private static void emit(final DiagLogger log) {
            log.info("fast class");
        }
    }

    /**
     * Supplies Byte Buddy's generated naming marker.
     */
    @SuppressWarnings("PMD.AvoidDollarSigns") // The binary class name is the input under test.
    private static final class ByteBuddy$Proxy {
        /**
         * Namespace for the generated frame.
         */
        private ByteBuddy$Proxy() {
        }

        private static void emit(final DiagLogger log) {
            log.info("byte buddy");
        }
    }
}
