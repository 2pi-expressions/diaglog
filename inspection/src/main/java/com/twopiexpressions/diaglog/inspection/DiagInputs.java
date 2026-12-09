// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Expands input paths and globs and reads supported log layouts with source provenance.
 */
public final class DiagInputs {
    /**
     * Prevents utility-class construction.
     */
    private DiagInputs() {
        throw new AssertionError("no instances");
    }

    /**
     * Expands files, directories, and glob patterns in deterministic order.
     *
     * <p>Directories contribute their regular files recursively. A glob is evaluated below the non-wildcard path
     * prefix before its first wildcard; it never silently changes the process working directory.</p>
     *
     * @param specifications input paths or glob patterns
     *
     * @return distinct normalized files in deterministic order
     *
     * @throws IOException when a directory cannot be traversed
     */
    public static List<Path> expand(final List<String> specifications) throws IOException {
        final LinkedHashSet<Path> expanded = new LinkedHashSet<>();
        for (final String specification : specifications) {
            Objects.requireNonNull(specification, "specification");
            if (specification.isBlank()) {
                throw new IllegalArgumentException("input specification must not be blank");
            }
            if (hasGlob(specification)) {
                expandGlob(specification, expanded);
            } else {
                expandPath(Path.of(specification), expanded);
            }
        }
        return List.copyOf(expanded);
    }

    /**
     * Reads events from each input file and passes them to a physical-order consumer.
     *
     * @param files normalized input files
     * @param consumer event consumer
     *
     * @throws IOException when an input cannot be read or decoded
     */
    public static void read(final List<Path> files, final Consumer<DiagEvent> consumer) throws IOException {
        read(files, consumer, ZoneId.systemDefault());
    }

    /**
     * Reads each file according to its first nonblank line. JUL header times use the supplied zone.
     *
     * @param files normalized input files
     * @param consumer event consumer
     * @param providerZone zone for JUL headers without original occurrence times
     *
     * @throws IOException when an input cannot be read or decoded
     */
    public static void read(
        final List<Path> files, final Consumer<DiagEvent> consumer, final ZoneId providerZone
    ) throws IOException {
        new DiagInputOptions(new DiagInputTime(providerZone, null), null)
        .read(files, consumer, /* boundedLines= */ false);
    }

    /**
     * Reads a complete recording in event order. Compact segment sets are ordered by sequence within each
     * run before applying any query. Other recording profiles use the configured lateness bound.
     *
     * @param files normalized input files
     * @param providerZone zone for local JUL header times
     * @param maxLateness accepted delay for native JSON Lines and JUL inputs
     * @param memoryBudget maximum estimated reorder state in bytes
     *
     * @return ordered events
     *
     * @throws IOException when an input cannot be read or decoded
     */
    public static List<DiagEvent> readOrdered(
        final List<Path> files, final ZoneId providerZone, final Duration maxLateness, final long memoryBudget
    ) throws IOException {
        return readOrdered(files, new DiagInputTime(providerZone, null), maxLateness, memoryBudget);
    }

    /**
     * Reads a complete recording with an explicit clock for local or undated provider timestamps.
     *
     * @param files normalized input files
     * @param time source zone and optional source date
     * @param maxLateness accepted deferred-delivery interval
     * @param memoryBudget maximum estimated reorder state in bytes
     *
     * @return ordered events
     *
     * @throws IOException when an input cannot be read or decoded
     */
    public static List<DiagEvent> readOrdered(
        final List<Path> files, final DiagInputTime time, final Duration maxLateness, final long memoryBudget
    ) throws IOException {
        return new DiagInputOptions(time, null).readOrdered(files, maxLateness, memoryBudget);
    }

    /**
     * Expands one ordinary path.
     *
     * @param path file or directory
     * @param expanded output set
     *
     * @throws IOException when the path is absent or cannot be traversed
     */
    private static void expandPath(final Path path, final LinkedHashSet<Path> expanded) throws IOException {
        final Path normalized = path.toAbsolutePath().normalize();
        if (Files.isRegularFile(normalized)) {
            expanded.add(normalized);
        } else if (Files.isDirectory(normalized)) {
            try (Stream<Path> descendants = Files.walk(normalized)) {
                descendants.filter(Files::isRegularFile)
                .map(Path::normalize)
                .sorted()
                .forEach(expanded::add);
            }
        } else {
            throw new IOException("input does not exist or is not a regular file/directory: " + path);
        }
    }

    /**
     * Expands one glob below its safe static prefix.
     *
     * @param specification glob text
     * @param expanded output set
     *
     * @throws IOException when the root cannot be traversed or nothing matches
     */
    private static void expandGlob(
        final String specification,
        final LinkedHashSet<Path> expanded
    ) throws IOException {
        final Path absolutePattern = Path.of(specification).toAbsolutePath().normalize();
        final Path root = staticRoot(absolutePattern);
        if (!Files.isDirectory(root)) {
            throw new IOException("glob root is not a directory: " + root);
        }
        final PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + absolutePattern);
        final List<Path> matches = new ArrayList<>();
        try (Stream<Path> descendants = Files.walk(root)) {
            descendants.filter(Files::isRegularFile)
            .map(Path::normalize)
            .filter(matcher::matches)
            .forEach(matches::add);
        }
        matches.sort(Comparator.naturalOrder());
        if (matches.isEmpty()) {
            throw new IOException("glob matched no files: " + specification);
        }
        expanded.addAll(matches);
    }

    /**
     * Finds the existing prefix before a pattern's first wildcard component.
     *
     * @param pattern absolute normalized pattern
     *
     * @return traversal root
     */
    private static Path staticRoot(final Path pattern) {
        Path root = Objects.requireNonNull(pattern.getRoot(), "absolute glob root");
        for (final Path component : pattern) {
            if (hasGlob(component.toString())) {
                break;
            }
            root = root.resolve(component);
        }
        return root;
    }

    /**
     * Detects the supported glob metacharacters.
     *
     * @param text candidate path
     *
     * @return whether it contains a glob expression
     */
    private static boolean hasGlob(final String text) {
        return (
            text.indexOf('*') >= 0 || text.indexOf('?') >= 0 || text.indexOf('[') >= 0
            || text.indexOf('{') >= 0
        );
    }
}
