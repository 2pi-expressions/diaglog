// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import com.twopiexpressions.diaglog.DiagTextToken;
import com.twopiexpressions.diaglog.DiagValue;
import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Strict JSON Lines, JSON, and YAML codec for normalized events.
 */
public final class DiagEventCodec {
    /**
     * Strict JSON mapper shared by stateless codec calls.
     */
    private static final ObjectMapper JSON = mapper(new ObjectMapper(
        JsonFactory.builder().disable(JsonFactory.Feature.CANONICALIZE_FIELD_NAMES).build()
    ));

    /**
     * Requires one JSON event per line. Decode decimal context values without rounding through binary floats.
     */
    private static final ObjectReader JSON_LINE = (
        JSON.readerFor(DiagEvent.class)
        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
    );

    /**
     * YAML mapper used only for bounded document output.
     */
    private static final ObjectMapper YAML = mapper(new ObjectMapper(new YAMLFactory()));

    /**
     * Prevents utility-class construction.
     */
    private DiagEventCodec() {
        throw new AssertionError("no instances");
    }

    /**
     * Reads one normalized event from a JSON Lines record.
     *
     * @param line complete JSON object
     *
     * @return decoded event
     *
     * @throws IOException when syntax or a field contract is invalid
     */
    public static DiagEvent readJsonLine(final String line) throws IOException {
        final @Nullable DiagEvent event = JSON_LINE.readValue(line);
        if (event == null) {
            throw new IOException("expected a DiagLog event object");
        }
        return event;
    }

    /**
     * Renders one append-safe JSON Lines record.
     *
     * @param event normalized event
     *
     * @return compact JSON without a trailing newline
     */
    public static String writeJsonLine(final DiagEvent event) {
        return writeRow(Objects.requireNonNull(event, "event"));
    }

    /**
     * Encodes a normalized event or a projection with materialized context.
     *
     * @param row event or expanded row
     *
     * @return compact JSON without a trailing newline
     */
    @PackageAccess(reason = "The shared renderer also emits projected rows one at a time.")
    static String writeRow(final Object row) {
        try {
            return JSON.writeValueAsString(row);
        } catch (final JsonProcessingException failure) {
            throw new IllegalArgumentException("event cannot be represented as JSON", failure);
        }
    }

    /**
     * Encodes a compact text payload using the native diagnostic value and exception encoders.
     *
     * @param value JSON payload
     *
     * @return encoded payload safe for a single display line
     */
    @PackageAccess(reason = "Compact and native records share the same typed value encoding.")
    static String writeTextJson(final Object value) {
        try {
            return DiagTextToken.escapeJsonControls(JSON.writeValueAsString(value));
        } catch (final JsonProcessingException failure) {
            throw new IllegalArgumentException("text payload cannot be represented as JSON", failure);
        }
    }

    /**
     * Reads one complete JSON value from a compact text column.
     *
     * @param column encoded column
     * @param type expected value type
     * @param <T> decoded value type
     *
     * @return decoded non-null value
     *
     * @throws IOException when the column is invalid
     */
    @PackageAccess(reason = "The compact reader shares the structured payload policy of native events.")
    static <T> T readTextJson(final String column, final Class<T> type) throws IOException {
        final @Nullable T value = (
            JSON.readerFor(type)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .readValue(column)
        );
        if (value == null) {
            throw new IOException("expected " + type.getSimpleName() + " in text payload");
        }
        return value;
    }

    /**
     * Renders a bounded event collection as indented JSON.
     *
     * @param events events in presentation order
     *
     * @return JSON document
     */
    public static String writeJson(final List<DiagEvent> events) {
        return write(JSON, events);
    }

    /**
     * Renders a bounded event collection as YAML.
     *
     * @param events events in presentation order
     *
     * @return YAML document
     */
    public static String writeYaml(final List<DiagEvent> events) {
        return write(YAML, events);
    }

    /**
     * Writes projected rows as one structured document.
     *
     * @param rows projected event rows
     * @param format JSON or YAML
     *
     * @return structured document
     */
    @PackageAccess(reason = "The shared renderer emits JSON and YAML with the same materialized fields.")
    static String writeRows(final List<ExpandedEvent> rows, final DiagRenderer.Format format) {
        return write(format == DiagRenderer.Format.YAML ? YAML : JSON, rows);
    }

    /**
     * Preserves the original event fields alongside typed effective context.
     *
     * @param event normalized event
     * @param effectiveContext reconstructed diagnostic values
     */
    @PackageAccess(reason = "The renderer constructs the optional serialization projection.")
    record ExpandedEvent(@JsonUnwrapped DiagEvent event, Map<String, DiagValue> effectiveContext) {
    }

    /**
     * Applies the strict common mapper policy.
     *
     * @param mapper mapper to configure
     *
     * @return configured mapper
     */
    private static ObjectMapper mapper(final ObjectMapper mapper) {
        final SimpleModule diagnosticValues = new SimpleModule("DiagLog diagnostic values");
        diagnosticValues.addSerializer(DiagValue.class, new DiagValueSerializer());
        return (
            mapper.registerModule(diagnosticValues)
            .registerModule(new ParameterNamesModule())
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        );
    }

    /**
     * Renders a bounded collection with the selected mapper.
     *
     * @param mapper selected mapper
     * @param events events to render
     *
     * @return rendered document
     */
    private static String write(final ObjectMapper mapper, final List<?> events) {
        try {
            return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(List.copyOf(events));
        } catch (final JsonProcessingException failure) {
            throw new IllegalArgumentException("events cannot be represented", failure);
        }
    }

    /**
     * Writes one retained diagnostic value as its native JSON/YAML scalar or structure.
     */
    private static final class DiagValueSerializer extends JsonSerializer<DiagValue> {
        /**
         * Creates the stateless serializer.
         */
        private DiagValueSerializer() {
            super();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void serialize(
            final DiagValue value,
            final JsonGenerator generator,
            final SerializerProvider provider
        ) throws IOException {
            generator.writeObject(value.toNativeValue());
        }
    }
}
