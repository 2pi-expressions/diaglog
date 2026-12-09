// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.Locale;

/**
 * One typed column in a declared text layout.
 *
 * @param field normalized event field
 * @param type representation of that field in the original text
 */
@PackageAccess(reason = "The custom layout validates its declarations before reading records.")
record LayoutColumn(Field field, Type type) {
    /**
     * Parses a field name with an optional type, such as `delivery:java`.
     *
     * @param declaration field declaration from the layout
     *
     * @return validated field and type
     */
    @PackageAccess(reason = "The layout reads positional declarations from its columns array.")
    static LayoutColumn parse(final String declaration) {
        final int separator = declaration.indexOf(':');
        final String name = separator < 0 ? declaration : declaration.substring(0, separator);
        final Field field = Field.valueOf(name.toUpperCase(Locale.ROOT).replace('-', '_'));
        final Type type = (
            separator < 0 ? field.defaultType
            : Type.valueOf(declaration.substring(separator + 1).toUpperCase(Locale.ROOT))
        );
        if (!field.accepts(type)) {
            throw new IllegalArgumentException("invalid type for layout column " + declaration);
        }
        return new LayoutColumn(field, type);
    }

    /**
     * Field meanings used by the inspection model.
     */
    @PackageAccess(reason = "The layout reader projects known fields without reflectively binding names.")
    enum Field {
        /**
         * Timestamp on provider write or delivery.
         */
        DELIVERY(Type.ISO),

        /**
         * Earlier time at which the event occurred.
         */
        OCCURRENCE(Type.ISO),

        /**
         * Diagnostic severity.
         */
        LEVEL(Type.TEXT),

        /**
         * Displayed message.
         */
        MESSAGE(Type.TEXT),

        /**
         * Displayed category.
         */
        LOGGER(Type.TEXT),

        /**
         * Displayed thread.
         */
        THREAD(Type.TEXT),

        /**
         * Reported source coordinate.
         */
        CALL_SITE(Type.TEXT),

        /**
         * Record-local diagnostic context.
         */
        CONTEXT(Type.JSON);

        /**
         * Representation used when the declaration omits it.
         */
        private final Type defaultType;

        /**
         * Binds a field to its default representation.
         *
         * @param defaultType representation for a bare field name
         */
        Field(final Type defaultType) {
            this.defaultType = defaultType;
        }

        /**
         * Validates a representation for the field.
         *
         * @param candidate requested representation
         *
         * @return whether the field can be decoded from that representation
         */
        private boolean accepts(final Type candidate) {
            return candidate == defaultType || switch (defaultType) {
                case ISO -> candidate == Type.JAVA;
                case JSON -> candidate == Type.DELTA;
                default -> candidate == Type.QUOTED;
            };
        }
    }

    /**
     * Recognized physical representations.
     */
    @PackageAccess(reason = "Tokenization uses the declared type to recognize structured column boundaries.")
    enum Type {
        /**
         * Literal text bounded by the configured separator.
         */
        TEXT,

        /**
         * JSON string with escape handling.
         */
        QUOTED,

        /**
         * ISO date-time or time of day.
         */
        ISO,

        /**
         * Java provider time with optional space and comma separators.
         */
        JAVA,

        /**
         * JSON object of context fields.
         */
        JSON,

        /**
         * JSON context delta with set and remove fields.
         */
        DELTA,
    }
}
