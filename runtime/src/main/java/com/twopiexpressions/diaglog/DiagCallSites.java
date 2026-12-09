// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import com.twopiexpressions.humanizer.java.annotations.PackageAccess;
import java.util.List;
import java.util.ServiceLoader;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Recognizes logging and widely used interception frames without resolving any classes.
 */
@PackageAccess(reason = "The manager applies this stack policy only when capturing optional message coordinates.")
final class DiagCallSites {
    /**
     * Stack infrastructure that delegates logging: DiagLog itself, the JDK's reflection, proxies and platform logging,
     * and the logging libraries that provider modules declare. Spring classes can emit their own diagnostics, so only
     * their generated proxy names are filtered below.
     */
    // DiagLog's own loader, not whichever thread first captures a call site, decides which provider modules it sees.
    @SuppressWarnings("PMD.UseProperClassLoader")
    private static final List<String> INFRASTRUCTURE = Stream.concat(
        Stream.of(
            "com.twopiexpressions.diaglog.", "java.lang.reflect.", "java.lang.invoke.", "jdk.internal.reflect.",
            "jdk.proxy", "com.sun.proxy.", "java.lang.System$Logger", "jdk.internal.logger.", "sun.util.logging.",
            "org.aspectj.", "net.sf.cglib.", "net.bytebuddy.", "org.jboss.weld."
        ),
        ServiceLoader.load(DiagLoggingLibrary.class, DiagCallSites.class.getClassLoader()).stream()
        .flatMap(library -> library.get().packages().stream())
    ).toList();

    /**
     * Visits only as many frames as needed and uses the default name-only StackWalker.
     */
    private static final StackWalker WALKER = StackWalker.getInstance();

    /**
     * Prevents construction of a stateless selector.
     */
    private DiagCallSites() {
    }

    /**
     * Resolves the closest application frame without class loading or retaining caller objects.
     *
     * @return stack coordinates when an application frame is available
     */
    @PackageAccess(reason = "Only the runtime manager selects when a producer stack may be read.")
    static @Nullable StackTraceElement capture() {
        return WALKER.walk(
            frames -> frames
            .filter(frame -> isApplicationFrame(frame.getClassName()))
            .map(StackWalker.StackFrame::toStackTraceElement)
            .findFirst().orElse(null)
        );
    }

    /**
     * Tests frameworks by package and generated proxies by their stable binary-name markers.
     *
     * @param name binary class name from a stack frame
     *
     * @return whether this frame can represent an application method
     */
    private static boolean isApplicationFrame(final String name) {
        return (
            INFRASTRUCTURE.stream().noneMatch(name::startsWith)
            && !name.contains("$$SpringCGLIB$$")
            && !name.contains("$$EnhancerBy")
            && !name.contains("$$FastClassBy")
            && !name.contains("$ByteBuddy$")
        );
    }
}
