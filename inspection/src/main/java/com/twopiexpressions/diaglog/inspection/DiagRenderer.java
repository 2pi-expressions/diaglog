// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.diaglog.DiagValue;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Shared structured and human-readable renderers for ordered inspection results.
 */
public final class DiagRenderer {
    /**
     * Ends an inline code span and advances to the next Markdown line.
     */
    private static final String CODE_LINE_END = "`\n";

    /**
     * Separates Markdown paragraphs without introducing a list item.
     */
    private static final String PARAGRAPH_BREAK = "\n\n";

    /**
     * Supported output families.
     */
    public enum Format {
        /**
         * Append-safe native normalized JSON Lines.
         */
        JSON_LINES,

        /**
         * Bounded indented JSON document.
         */
        JSON,

        /**
         * Bounded YAML document.
         */
        YAML,

        /**
         * Human/agent-oriented Markdown.
         */
        MARKDOWN,
    }

    /**
     * Prevents utility-class construction.
     */
    private DiagRenderer() {
        throw new AssertionError("no instances");
    }

    /**
     * Renders ordered events using the selected family.
     *
     * @param events events in presentation order
     * @param format output family
     * @param fullContext whether output includes reconstructed complete context
     *
     * @return rendered text ending in a newline when nonempty
     */
    public static String render(
        final List<DiagEvent> events,
        final Format format,
        final boolean fullContext
    ) {
        return renderSelection(events, events, format, fullContext);
    }

    /**
     * Renders a subset of ordered events using the original stream to recover context hidden by the selection.
     *
     * @param orderedEvents complete restored event stream, including structural records
     * @param selectedEvents instances from the ordered stream to display, in presentation order
     * @param format output family
     * @param fullContext whether output includes reconstructed complete context
     *
     * @return rendered text ending in a newline when nonempty
     */
    public static String renderSelection(
        final List<DiagEvent> orderedEvents,
        final List<DiagEvent> selectedEvents,
        final Format format,
        final boolean fullContext
    ) {
        Objects.requireNonNull(orderedEvents, "orderedEvents");
        Objects.requireNonNull(selectedEvents, "selectedEvents");
        Objects.requireNonNull(format, "format");
        final Map<DiagEvent, Map<String, DiagValue>> contexts = (
            fullContext ? selectedContexts(orderedEvents, selectedEvents) : Map.of()
        );
        final String rendered = (
            format == Format.MARKDOWN
            ? markdown(selectedEvents, contexts) : structured(selectedEvents, format, fullContext, contexts)
        );
        return rendered.isEmpty() || rendered.endsWith("\n") ? rendered : rendered + '\n';
    }

    /**
     * Writes a machine-readable document with optional materialized context.
     *
     * @param selected ordered result rows
     * @param format structured output format
     * @param fullContext whether to include effective context
     * @param contexts effective context for selected events
     *
     * @return rendered output
     */
    private static String structured(
        final List<DiagEvent> selected,
        final Format format,
        final boolean fullContext,
        final Map<DiagEvent, Map<String, DiagValue>> contexts
    ) {
        if (fullContext) {
            final List<DiagEventCodec.ExpandedEvent> rows = (
                selected.stream()
                .map(event -> new DiagEventCodec.ExpandedEvent(event, Objects.requireNonNull(contexts.get(event))))
                .toList()
            );
            return format == Format.JSON_LINES ? jsonLines(rows) : DiagEventCodec.writeRows(rows, format);
        }
        return switch (format) {
            case JSON_LINES -> jsonLines(selected);
            case JSON -> DiagEventCodec.writeJson(selected);
            case YAML -> DiagEventCodec.writeYaml(selected);
            case MARKDOWN -> throw new AssertionError(format);
        };
    }

    /**
     * Replays structural records before selection and retains snapshots only for displayed events.
     *
     * @param orderedEvents complete restored event stream
     * @param selectedEvents exact event instances being displayed
     *
     * @return effective context by selected event instance
     */
    private static Map<DiagEvent, Map<String, DiagValue>> selectedContexts(
        final List<DiagEvent> orderedEvents,
        final List<DiagEvent> selectedEvents
    ) {
        final IdentityHashMap<DiagEvent, Map<String, DiagValue>> contexts = new IdentityHashMap<>();
        selectedEvents.forEach(event -> contexts.put(event, Map.of()));
        final DiagContextReplay replay = new DiagContextReplay();
        for (final DiagEvent event : orderedEvents) {
            final Map<String, DiagValue> effective = replay.apply(event);
            contexts.replace(event, effective);
        }
        return contexts;
    }

    /**
     * Renders append-safe native events.
     *
     * @param events events in presentation order
     *
     * @return JSON Lines text
     */
    private static String jsonLines(final List<?> events) {
        final StringBuilder rendered = new StringBuilder();
        for (final Object event : events) {
            rendered.append(DiagEventCodec.writeRow(event)).append('\n');
        }
        return rendered.toString();
    }

    /**
     * Renders a navigable Markdown transcript.
     *
     * @param events events in presentation order
     * @param contexts effective context by event, or empty when context display is disabled
     *
     * @return Markdown document
     */
    private static String markdown(
        final List<DiagEvent> events,
        final Map<DiagEvent, Map<String, DiagValue>> contexts
    ) {
        final StringBuilder rendered = new StringBuilder(256).append("# DiagLog inspection\n\n");
        for (final DiagEvent event : events) {
            final Map<String, DiagValue> effective = contexts.getOrDefault(event, Map.of());

            rendered.append("## ").append(event.getTimestamp()).append(" — ").append(event.getLevel());
            if (!event.getCategory().isEmpty()) {
                rendered.append(" — `").append(escapeCode(event.getCategory())).append('`');
            }
            rendered.append(PARAGRAPH_BREAK);

            appendCoordinates(rendered, event);

            rendered.append("- Source: `").append(escapeCode(event.getSource())).append(':')
            .append(event.getSourceLine()).append("`\n\n")
            .append(escapeText(event.getMessage())).append(PARAGRAPH_BREAK);

            if (!effective.isEmpty()) {
                rendered.append("Context:\n\n");
                effective.forEach(
                    (key, value) -> rendered.append("- `")
                    .append(escapeCode(key)).append("`: `").append(escapeCode(value.toLogString())).append(
                        CODE_LINE_END
                    )
                );
                rendered.append('\n');
            }
            final String callSite = event.getCallSite();
            if (callSite != null) {
                rendered.append("Call site: ").append(escapeText(callSite)).append(PARAGRAPH_BREAK);
            }
            final @Nullable DiagFailure failure = event.getFailure();
            if (failure != null) {
                appendFailure(rendered, failure, "Failure");
            }
        }
        return rendered.toString();
    }

    /**
     * Renders the coordinates supported by the source profile.
     *
     * @param rendered destination
     * @param event event to describe
     */
    private static void appendCoordinates(final StringBuilder rendered, final DiagEvent event) {
        switch (event.getBasis()) {
            case NATIVE -> {
                rendered.append("- Runtime/sequence: `").append(escapeCode(event.getRuntimeId())).append('/')
                .append(event.getSequence()).append("`\n- Thread: `").append(event.getThreadId()).append(' ')
                .append(escapeCode(event.getThreadName())).append("`\n- Request/scope/outer: `")
                .append(event.getRequestSequence()).append('/')
                .append(event.getScopeSequence()).append('/').append(event.getOuterScopeSequence()).append(
                    CODE_LINE_END
                );
            }
            case COMPACT_TEXT -> {
                rendered.append("- Runtime/sequence: `").append(escapeCode(event.getRuntimeId())).append('/')
                .append(event.getSequence()).append("`\n- Scope: `")
                .append(DiagContextReplay.requiredOpening(event)).append(CODE_LINE_END);
            }
            case PROVIDER_DELIVERY -> {
                rendered.append("- Thread: `").append(escapeCode(event.getThreadName()))
                .append("`\n- Coordinates: provider delivery time and source line.\n");
            }
            case LAYOUT_TEXT -> {
                final Map<String, DiagValue> fields = event.getProviderFields();
                final @Nullable DiagValue occurrence = fields.get(LayoutTextReader.OCCURRENCE);
                final @Nullable DiagValue delivery = fields.get(LayoutTextReader.DELIVERY);
                if (occurrence != null) {
                    rendered.append("- Occurrence time: `").append(escapeCode(occurrence.toLogString())).append(
                        CODE_LINE_END
                    );
                }
                if (delivery != null) {
                    rendered.append("- Delivery time: `").append(escapeCode(delivery.toLogString())).append(
                        CODE_LINE_END
                    );
                }
                if (!event.getThreadName().isEmpty()) {
                    rendered.append("- Thread: `").append(escapeCode(event.getThreadName())).append(CODE_LINE_END);
                }
            }
            default -> {
                rendered.append("- Coordinate basis: ").append(event.getBasis())
                .append("\n- Runtime identity, original thread, and typed scope context are unavailable.\n");
            }
        }
    }

    /**
     * Renders one structured failure recursively.
     *
     * @param rendered destination
     * @param failure failure to render
     * @param relation failure's relationship to the enclosing exception
     */
    private static void appendFailure(
        final StringBuilder rendered,
        final DiagFailure failure,
        final String relation
    ) {
        rendered.append("### ").append(relation)
        .append(" — `").append(escapeCode(failure.getType())).append("`\n\n");

        final @Nullable String message = failure.getMessage();
        if (message != null) {
            rendered.append(escapeText(message)).append(PARAGRAPH_BREAK);
        }
        rendered.append("```text\n");
        failure.getStack().forEach(frame -> rendered.append(frame).append('\n'));
        rendered.append("```\n\n");
        final @Nullable DiagFailure cause = failure.getCause();
        if (cause != null) {
            appendFailure(rendered, cause, "Caused by");
        }
        for (final DiagFailure suppressed : failure.getSuppressed()) {
            appendFailure(rendered, suppressed, "Suppressed");
        }
    }

    /**
     * Escapes Markdown code-span delimiters.
     *
     * @param value source text
     *
     * @return safe code-span content
     */
    private static String escapeCode(final String value) {
        return value.replace("`", "\\`");
    }

    /**
     * Escapes active Markdown/HTML punctuation while retaining readable text.
     *
     * @param value source text
     *
     * @return safe Markdown text
     */
    private static String escapeText(final String value) {
        return value.replace("\\", "\\\\").replace("<", "&lt;").replace(">", "&gt;");
    }
}
