package com.moakiee.ae2lt.client.tianshu;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class TianshuPolymorphIntegrationSourceContractTest {
    @Test
    void optionalBootstrapGuardsApiClassLoadingAndRegistersTianshuScreens() throws Exception {
        var bootstrap = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/compat/TianshuPolymorphCompatBootstrap.java"));
        var integration = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/compat/TianshuPolymorphClientCompat.java"));
        var patternWidget = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/compat/TianshuPatternTerminalWidget.java"));
        var selection = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuRecipeSelection.java"));
        var craftingWidget = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/compat/TianshuCraftingTerminalWidget.java"));
        var craftingMenu = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/menu/TianshuCraftingTermMenu.java"));

        assertTrue(bootstrap.contains("isLoaded(\"polymorph\")"));
        assertTrue(bootstrap.contains("TianshuPolymorphClientCompat::register"));
        assertTrue(integration.contains("isLoaded(\"polyeng\")"));
        assertTrue(integration.contains("screen instanceof TianshuPatternEncodingTermScreen<?>"));
        assertTrue(integration.contains("screen instanceof TianshuCraftingTermScreen<?>"));
        assertTrue(selection.contains("tianshuMode == TianshuEncodingMode.CRAFTING"));
        assertTrue(patternWidget.contains("refreshPolymorphRecipe()"));

        assertTrue(craftingWidget.contains("TianshuWorkPage.CRAFTING"));
        assertTrue(craftingWidget.contains("TianshuWorkPage.SMITHING"));
        assertTrue(craftingWidget.contains("hasCompactWorkArea()"));
        assertTrue(craftingWidget.contains("refreshPolymorphRecipe(page)"));
        assertTrue(craftingWidget.contains("super.getOutputSprites()"));

        assertTrue(craftingMenu.contains("sendClientAction(\"polyeng$selectRecipe\")"));
        assertTrue(craftingMenu.contains("registerClientAction(\"refreshSmithing\""));
        assertTrue(craftingMenu.contains("smithing.createResult()"));
    }
}
