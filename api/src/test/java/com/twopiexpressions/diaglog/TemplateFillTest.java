// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Checks how a message template's {@code {}} placeholders are filled, including the escapes.
 */
final class TemplateFillTest {
    /**
     * Creates the test fixture used by JUnit.
     */
    TemplateFillTest() {
    }

    @Test
    void fillsEachPlaceholderWithTheNextArgumentInOrder() {
        assertEquals("loaded 3 of 7", DiagMessageArguments.fill("loaded {} of {}", "3", "7"), "placeholders in order");
        assertEquals("null value", DiagMessageArguments.fill("{} value", String.valueOf((Object) null)), "null text");
    }

    @Test
    void leavesTheTemplateAsWrittenWithoutArguments() {
        assertEquals("keep \\{} and {}", DiagMessageArguments.fill("keep \\{} and {}"), "no argument, no change");
    }

    @Test
    void keepsSurplusPlaceholdersAndIgnoresSurplusArguments() {
        assertEquals("a and {}", DiagMessageArguments.fill("{} and {}", "a"), "an unfilled placeholder stays");
        assertEquals("only a", DiagMessageArguments.fill("only {}", "a", "b"), "an unused argument is ignored");
        assertEquals("no placeholder", DiagMessageArguments.fill("no placeholder", "a"), "nothing to fill");
    }

    @Test
    void writesAnEscapedPlaceholderLiterallyWithoutTakingAnArgument() {
        assertEquals("literal {} then a", DiagMessageArguments.fill("literal \\{} then {}", "a"), "escaped braces");
        assertEquals("{}a", DiagMessageArguments.fill("\\{}{}", "a"), "an escape at the start");
    }

    @Test
    void keepsOneBackslashOfADoubledEscapeAndFillsThePlaceholder() {
        assertEquals("path \\a", DiagMessageArguments.fill("path \\\\{}", "a"), "doubled escape fills");
    }
}
