// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

package com.twopiexpressions.diaglog.inspection;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.twopiexpressions.diaglog.DiagContext;
import com.twopiexpressions.diaglog.DiagLogManager;
import com.twopiexpressions.diaglog.DiagLoggingConfiguration;
import com.twopiexpressions.diaglog.DiagRecord;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Checks that compact files and normalized JSON retain provider metadata independently.
 */
final class TextDiagProviderFieldsTest {
    /**
     * Creates the JUnit fixture.
     */
    TextDiagProviderFieldsTest() {
    }

    @Test
    void roundTripsProviderFieldsOutsideApplicationContext(@TempDir final Path directory) throws IOException {
        final List<DiagRecord> delivered = new ArrayList<>();

        DiagLogManager.create(DiagLoggingConfiguration.defaults(), delivered::add)
        .logger("example.ProviderFields").with("level", "application field").info("library notice");

        final DiagContext provider = DiagContext.copyOf(Map.of(
            "backend", "jul", "level", "NOTICE", "levelValue", 850, "callSite", "example.Library.notify"
        ));
        final String line = DiagTextLayout.defaults().formatWithProvider(delivered.getFirst(), provider);
        final Path file = Files.writeString(
            directory.resolve("provider.diaglog"),
            DiagTextLayout.defaults().header("provider-fields") + '\n' + line + '\n'
        );
        final DiagEvent event = DiagInputs.readOrdered(
            List.of(file), ZoneOffset.UTC, Duration.ZERO, 1024 * 1024
        ).getFirst();
        assertEquals("example.Library.notify", event.getCallSite(), "use the available provider source");
        assertEquals("application field", event.getContextAdditions().get("level").toLogString(), "keep app context");
        assertEquals(provider.values(), event.getProviderFields(), "round trip native fields separately");
        assertEquals(
            event.getProviderFields(),
            DiagEventCodec.readJsonLine(DiagEventCodec.writeJsonLine(event)).getProviderFields(),
            "normalized JSON exports preserve the provider's types"
        );
    }
}
