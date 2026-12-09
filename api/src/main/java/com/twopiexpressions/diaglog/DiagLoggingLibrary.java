// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog;

import java.util.List;

/**
 * Names the packages of a logging library whose code can stand between the application and DiagLog on the call stack.
 *
 * <p>When DiagLog captures call sites, it records the first frame that belongs neither to DiagLog nor to such a
 * library: the application code that logged. A provider module declares its library by listing an implementation in
 * {@code META-INF/services/com.twopiexpressions.diaglog.DiagLoggingLibrary}. An application whose logging passes
 * through a bridge that no provider module declares can list its own implementation the same way.</p>
 */
@FunctionalInterface
public interface DiagLoggingLibrary {
    /**
     * Returns the beginnings of the library's class names.
     *
     * @return prefixes of binary class names, such as a package name followed by a dot
     */
    List<String> packages();
}
