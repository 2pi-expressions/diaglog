// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.jcl;

import org.apache.commons.logging.LogFactory;
import org.apache.commons.logging.impl.Slf4jLogFactory;

/**
 * Connects Commons Logging callers to the same SLF4J backend used by DiagLog.
 *
 * <p>Install the DiagLog capture wrapper at the selected backend's synchronous delivery point. This preserves the
 * backend's layout, severity policy and native throwable while adding DiagLog sequence and scope metadata.</p>
 */
public final class JclDiagLog {
    /**
     * Prevents instances of the JCL factory namespace.
     */
    private JclDiagLog() {
    }

    /**
     * Selects Commons Logging's SLF4J route explicitly, with no need to discover a JCL factory.
     *
     * @return JCL factory for obtaining application or library loggers
     */
    public static LogFactory usingSlf4j() {
        return new Slf4jLogFactory();
    }
}
