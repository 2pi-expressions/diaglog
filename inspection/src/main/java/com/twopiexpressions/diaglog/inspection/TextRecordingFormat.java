// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Framing and identity of one compact text segment.
 *
 * @param layout column layout
 * @param runtime run ID
 * @param separateKind whether severity and record kind use separate columns
 */
@PackageAccess(reason = "The compact reader needs both declared and inferred framing.")
record TextRecordingFormat(DiagTextLayout layout, String runtime, boolean separateKind) {
    /**
     * Invariant timestamp, type, sequence and scope prefix, including the optional v1 kind.
     */
    private static final Pattern EVENT_PREFIX = Pattern.compile(
        "[+-]?\\d{4,10}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?Z"
        + "( \\| | )[A-Z_]+\\1#\\d+\\1([A-Z_]+\\1)?(?:-|#\\d+)\\1"
    );

    /**
     * Recognizes a compact file from its declaration or from the invariant event prefix.
     *
     * @param line first nonblank physical line
     *
     * @return whether the original file belongs to the compact format family
     */
    @PackageAccess(reason = "The input dispatcher and complete ordering recognize compact segment sets.")
    static boolean recognizes(final String line) {
        return DiagTextLayout.recognizes(line) || EVENT_PREFIX.matcher(line).lookingAt();
    }

    /**
     * Decodes the declaration written at the start of a compact segment.
     *
     * @param header versioned layout and identity
     *
     * @return declared framing
     *
     * @throws IOException when the header is invalid
     */
    @PackageAccess(reason = "Original and supplied compact headers use the same metadata grammar.")
    static TextRecordingFormat declared(final String header) throws IOException {
        final TextColumns metadata = new TextColumns(DiagTextLayout.headerMetadata(header), " ");
        final boolean separateKind = DiagTextLayout.hasSeparateKind(header);
        final DiagTextLayout layout = new DiagTextLayout(
            metadata.choice("context-first", "message-first")
            ? DiagTextLayout.PayloadOrder.CONTEXT_FIRST : DiagTextLayout.PayloadOrder.MESSAGE_FIRST,

            metadata.choice("pipe", "space") ? DiagTextLayout.Separator.PIPE : DiagTextLayout.Separator.SPACE,
            metadata.choice("bare", "quoted") ? DiagTextLayout.Quoting.AUTOMATIC : DiagTextLayout.Quoting.ALWAYS
        );
        final String runtime = metadata.text(/* bare= */ false);
        if (metadata.hasNext() || runtime.isBlank()) {
            throw new IOException("invalid compact recording header");
        }
        return new TextRecordingFormat(layout, runtime, separateKind);
    }

    /**
     * Identifies framing and payload order from a compact event with a known run ID.
     *
     * @param first first complete event
     * @param run known run ID
     *
     * @return framing that accepts both legal text quoting forms
     *
     * @throws IOException when the event prefix or payload is incomplete
     */
    @PackageAccess(reason = "Headerless compact files can supply their known run separately.")
    static TextRecordingFormat inferred(final String first, final String run) throws IOException {
        final Matcher prefix = EVENT_PREFIX.matcher(first);
        if (!prefix.lookingAt()) {
            throw new IOException("compact event prefix is missing");
        }
        final boolean separateKind = prefix.group(2) != null;
        final String separator = prefix.group(1);
        final TextColumns payload = new TextColumns(first.substring(prefix.end()), separator);
        payload.next(); // Logger.
        payload.next(); // Call site.
        final String token = payload.next();
        final DiagTextLayout layout = new DiagTextLayout(
            token.startsWith("{") || DiagTextLayout.ABSENT.equals(token)
            ? DiagTextLayout.PayloadOrder.CONTEXT_FIRST : DiagTextLayout.PayloadOrder.MESSAGE_FIRST,

            separator.length() == 1 ? DiagTextLayout.Separator.SPACE : DiagTextLayout.Separator.PIPE,
            DiagTextLayout.Quoting.AUTOMATIC
        );
        return new TextRecordingFormat(layout, run, separateKind);
    }
}
