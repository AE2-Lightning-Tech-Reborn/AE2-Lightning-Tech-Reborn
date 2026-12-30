package com.moakiee.ae2lt.crafting.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CraftConfirmLdlibRootContractTest {
    private static final Path JAVA = Path.of("src/main/java/com/moakiee/ae2lt");

    @Test
    void reportControlsAndCellsShareOneRootAndOneForegroundPass() throws Exception {
        String screen = Files.readString(JAVA.resolve("client/crafting/AE2LtCraftConfirmScreen.java"));
        String table = Files.readString(JAVA.resolve("client/crafting/AE2LtCraftConfirmTableRenderer.java"));
        assertEquals(1, screen.split("LdlibScreens.embed\\(", -1).length - 1);
        assertEquals(1, screen.split("LdlibScreens.renderForeground\\(", -1).length - 1);
        assertTrue(screen.contains("root.addChild(table.element())"));
        assertTrue(screen.contains("root.addChild(terminalStyle)"));
        assertTrue(screen.contains("removeWidget(terminalStyleAnchor)"));
        assertTrue(screen.contains("ae2lt$getCompositeWidgets().remove(\"scrollbar\")"));
        assertFalse(screen.contains("LdlibRowScroller"));
        assertFalse(table.contains("ModularUI"));
        assertFalse(table.contains("getWidget().render"));
        assertTrue(screen.contains("UIEventDispatcher.dispatchEvent(event)"));
    }

    @Test
    void nativeRoutingKeepsOnlyContextRouteAndGuardedSubmissionHooks() throws Exception {
        String mixin = Files.readString(JAVA.resolve("mixin/client/CraftConfirmReportRoutingMixin.java"));
        assertFalse(mixin.contains("WrapOperation"));
        assertFalse(mixin.contains("createReportButton"));
        assertTrue(mixin.contains("!((Object) this instanceof AE2LtCraftConfirmScreen)"));
        assertTrue(mixin.contains("state.ae2lt$shouldShowReport()"));
        assertTrue(mixin.contains("report.startJob()"));
    }

    @Test
    void retiredAdaptersHaveNoProductionConsumers() throws Exception {
        for (String adapter : new String[] {"LdlibTerminalStyleButton", "LdlibResizableTextButton"}) {
            try (var files = Files.walk(JAVA)) {
                var consumers = files.filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> !path.getFileName().toString().equals(adapter + ".java"))
                        .filter(path -> {
                            try {
                                return Files.readString(path).contains(adapter);
                            } catch (java.io.IOException failure) {
                                throw new java.io.UncheckedIOException(failure);
                            }
                        }).toList();
                assertTrue(consumers.isEmpty(), adapter + " production consumers: " + consumers);
            }
        }
    }
}
