// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Template messages written through the public level methods, as an application calls them.
 */
@SuppressWarnings("PMD.GuardLogStatement") // Unguarded calls are the application's spelling under test.
final class TemplateArgumentsTest {
    /**
     * Creates the fixture for JUnit.
     */
    TemplateArgumentsTest() {
    }

    @Test
    void convertsOnlyTheArgumentsThatTheTemplateWrites() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );
        final AtomicInteger conversions = new AtomicInteger();
        final Object surplus = new Object() {
            @Override
            public String toString() {
                conversions.incrementAndGet();
                throw new IllegalStateException("never written");
            }
        };
        final AtomicInteger captures = new AtomicInteger();
        final Loggable surplusLoggable = new Loggable() {
            @Override
            public String toLoggableString() {
                captures.incrementAndGet();
                return "never written";
            }
        };

        log.info("message {}", 1, surplus, surplusLoggable);

        assertEquals("message 1", records.getFirst().message(), "surplus arguments are ignored");
        assertEquals(0, conversions.get(), "a surplus argument is not converted to text");
        assertEquals(0, captures.get(), "a surplus loggable is not captured");
    }

    @Test
    // An application can pass a lone null; it must not throw.
    void writesALoneNullArgumentAsNull() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );

        // A bare null binds as the null array that this cast spells out; javac warns about the bare form.
        log.info("value {}", (Object[]) null);
        log.info("value {}", (Object) null);
        log.info("values {} {}", "first", (Object) null);
        log.info("values {} {}", "first", (Object[]) null);

        assertEquals(
            List.of("value null", "value null", "values first null", "values first null"),
            records.stream().map(DiagRecord::message).toList(),
            "a null argument is written as null"
        );
    }

    @Test
    void countsPlaceholdersByTheEscapingRulesThatFillThem() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );

        log.info("{} leads", "first", "unused");
        log.info("\\{} is literal, {} is filled", "only", "unused");
        log.info("a doubled \\\\{} escape fills", "it", "unused");

        assertEquals(
            List.of("first leads", "{} is literal, only is filled", "a doubled \\it escape fills"),
            records.stream().map(DiagRecord::message).toList(),
            "a placeholder at the start, an escaped one and one after a doubled escape take arguments as filled"
        );
    }

    @Test
    void leavesTheTemplateAfterTheLastArgumentAsWritten() {
        final List<DiagRecord> records = new ArrayList<>();
        final DiagLogger log = DiagLogManager.create(DiagLoggingConfiguration.defaults(), records::add).logger(
            getClass()
        );

        log.info("first {} then \\{} and {}", "one");

        assertEquals(
            "first one then \\{} and {}", records.getFirst().message(), "the rest of the template stays as written"
        );
    }
}
