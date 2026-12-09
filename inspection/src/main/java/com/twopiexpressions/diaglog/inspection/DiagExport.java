// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Shared file export for combined results and complete per-block documents.
 */
public final class DiagExport {
    /**
     * Utility class.
     */
    private DiagExport() {
        throw new AssertionError("no instances");
    }

    /**
     * Writes a complete result, replacing the destination only after rendering and writing succeed.
     *
     * @param file destination file
     * @param ordered original ordered events
     * @param result selected ordered events
     * @param format output format
     * @param fullContext whether to materialize inherited context
     *
     * @throws IOException when the destination cannot be written
     */
    public static void write(
        final Path file,
        final List<DiagEvent> ordered,
        final DiagSelection result,
        final DiagRenderer.Format format,
        final boolean fullContext
    ) throws IOException {
        final String rendered = DiagRenderer.renderSelection(ordered, result.events(), format, fullContext);
        writeFile(file, writer -> writer.write(rendered), /* requireAtomicMove= */ false);
    }

    /**
     * Writes one file per selected block with a one-based index in opening order.
     *
     * @param pattern destination path with an {index} placeholder in its filename
     * @param inputs original recording paths to protect against replacement
     * @param result block partitions to export
     * @param format output format
     * @param fullContext whether to materialize inherited context
     *
     * @return destinations in block opening order
     *
     * @throws IOException when an output path collides with an input or cannot be written
     */
    public static List<Path> writeBlocks(
        final Path pattern,
        final List<Path> inputs,
        final DiagSelection result,
        final DiagRenderer.Format format,
        final boolean fullContext
    ) throws IOException {
        final List<Path> destinations = blockDestinations(pattern, inputs, result.blocks().size());
        for (int index = 0; index < destinations.size(); index++) {
            final List<DiagEvent> block = result.blocks().get(index);
            final String rendered = DiagRenderer.render(block, format, fullContext);
            writeFile(destinations.get(index), writer -> writer.write(rendered), /* requireAtomicMove= */ false);
        }
        return destinations;
    }

    /**
     * Resolves all destination names before writing the first file.
     *
     * @param pattern filename pattern
     * @param inputs paths of original recordings
     * @param count number of matching blocks
     *
     * @return validated destinations
     *
     * @throws IOException when an input cannot be resolved or an output would overwrite an input
     */
    private static List<Path> blockDestinations(final Path pattern, final List<Path> inputs, final int count)
    throws IOException {
        final Path absolute = pattern.toAbsolutePath().normalize();
        final Path name = Objects.requireNonNull(absolute.getFileName(), "output filename");
        final Path folder = Objects.requireNonNull(absolute.getParent(), "output directory");
        if (!name.toString().contains("{index}")) {
            throw new IllegalArgumentException("split output filename pattern must contain {index}");
        }
        final Set<Path> originals = new HashSet<>();
        for (final Path input : inputs) {
            originals.add(input.toRealPath());
        }
        final List<Path> destinations = new ArrayList<>(count);
        for (int index = 1; index <= count; index++) {
            final String number = String.format(Locale.ROOT, "%04d", index);
            final Path destination = folder.resolve(name.toString().replace("{index}", number));
            if (
                Files.exists(destination)
                && (Files.isDirectory(destination) || originals.contains(destination.toRealPath()))
            ) {
                throw new IOException("split output would replace an input or directory: " + destination);
            }
            destinations.add(destination);
        }
        return List.copyOf(destinations);
    }

    /**
     * Inserts the split index before the final filename extension.
     *
     * @param file base output filename
     *
     * @return sibling filename pattern
     */
    public static Path splitPattern(final Path file) {
        final String name = Objects.requireNonNull(file.getFileName(), "output filename").toString();
        final int dot = name.lastIndexOf('.');
        final int insertion = dot > 0 ? dot : name.length();
        return file.resolveSibling(name.substring(0, insertion) + "-{index}" + name.substring(insertion));
    }

    /**
     * Uses a default filename for per-block output in a directory.
     *
     * @param directory output directory
     * @param format output format
     *
     * @return path pattern for the directory
     */
    public static Path directoryPattern(final Path directory, final DiagRenderer.Format format) {
        final String extension = switch (format) {
            case JSON_LINES -> "jsonl";
            case JSON -> "json";
            case YAML -> "yaml";
            case MARKDOWN -> "md";
        };
        return directory.resolve("block-{index}." + extension);
    }

    /**
     * Stages writer output before replacing the requested file.
     *
     * @param destination final output path
     * @param action supplies the staged output
     * @param requireAtomicMove whether the filesystem must support atomic replacement
     *
     * @throws IOException when writing or replacement fails
     */
    public static void writeFile(
        final Path destination, final OutputAction action, final boolean requireAtomicMove
    ) throws IOException {
        final Path absolute = destination.toAbsolutePath().normalize();
        final Path parent = absolute.getParent();
        if (parent == null) {
            throw new IOException("output has no parent directory: " + destination);
        }
        Files.createDirectories(parent);
        final Path temporary = Files.createTempFile(parent, ".diaglog-", ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                action.write(writer);
            }
            try {
                Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (final AtomicMoveNotSupportedException unsupported) {
                if (requireAtomicMove) {
                    throw unsupported;
                }
                Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Writes text to a caller-owned staged output.
     */
    @FunctionalInterface
    public interface OutputAction {
        /**
         * Emits text without closing the destination.
         *
         * @param writer destination
         *
         * @throws IOException when input or output fails
         */
        void write(Writer writer) throws IOException;
    }
}
