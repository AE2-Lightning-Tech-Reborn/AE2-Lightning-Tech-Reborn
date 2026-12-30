package com.moakiee.ae2lt.client.tianshu;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class TianshuRecipeViewerIntegrationSourceContractTest {
    @Test
    void optionalJeiAndEmiMixinsAreGatedBeforeExternalTypesLoad() throws Exception {
        String config = Files.readString(Path.of(
                "src/main/resources/ae2lt.recipeviewer.mixins.json"));
        String plugin = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/RecipeViewerMixinPlugin.java"));
        String metadata = Files.readString(Path.of(
                "src/main/templates/META-INF/neoforge.mods.toml"));

        assertTrue(config.contains("\"required\": false"));
        assertTrue(config.contains("RecipeViewerMixinPlugin"));
        assertFalse(config.contains("JeiEncodePatternTransferMixin"));
        assertTrue(config.contains("JeiRecipeTransferButtonControllerMixin"));
        assertTrue(config.contains("EmiEncodePatternTransferMixin"));
        assertTrue(config.contains("EmiRecipeTransferResultAccessor"));
        assertTrue(plugin.contains("getModFileById(\"ae2jeiintegration\")"));
        assertTrue(plugin.contains("getModFileById(\"emi\")"));
        assertTrue(metadata.contains("${mod_id}.recipeviewer.mixins.json"));
        assertTrue(metadata.contains("modId = \"emi\""));
    }

    @Test
    void emiRegistersRecipeHandlersForBothTianshuTerminalMenuTypes() throws Exception {
        String emiPlugin = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/integration/emi/AE2LTEmiPlugin.java"));

        assertTrue(emiPlugin.contains("TianshuPatternEncodingTermMenu.TYPE"));
        assertTrue(emiPlugin.contains(
                "new TianshuEmiEncodePatternHandler<>(TianshuPatternEncodingTermMenu.class)"));
        assertTrue(emiPlugin.contains("TianshuWirelessPatternEncodingTermMenu.TYPE"));
        assertTrue(emiPlugin.contains(
                "new TianshuEmiEncodePatternHandler<>(TianshuWirelessPatternEncodingTermMenu.class)"));
    }

    @Test
    void bothViewersObserveOnlyActualTransfersAndCaptureStableRecipeIdentity() throws Exception {
        String jei = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/integration/jei/TianshuPatternTransferHandler.java"));
        String emi = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/emi/EmiEncodePatternTransferMixin.java"));
        String context = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuRecipeTransferContext.java"));
        String transferButton = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/jei/"
                        + "JeiRecipeTransferButtonControllerMixin.java"));
        String jeiMetadata = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/"
                        + "compat/JeiRecipeTransferMetadata.java"));

        assertTrue(jei.contains("!doTransfer"));
        assertTrue(context.contains("menu.resetProcessingEncoding()"));
        assertTrue(jei.contains("TianshuRecipeTransferContext.clear"));
        assertTrue(jei.contains("captureVanillaRecipe"));
        assertTrue(jei.contains("fallback.sourceKey()"));
        assertFalse(jei.contains("if (ModList.get().isLoaded(\"emi\")) return;"));
        assertFalse(jei.contains(
                "!TianshuRecipeTransferContext.isSupportedCraftingRecipe(recipeBase)"));
        assertTrue(emi.contains("!doTransfer"));
        assertTrue(emi.contains("TianshuRecipeTransferContext.clear"));
        assertTrue(emi.contains("category.getId().toString()"));
        assertTrue(emi.contains("emiRecipe.getId().toString()"));
        assertTrue(emi.contains("getWorkstations"));
        assertTrue(emi.contains("addDefaultAlias"));
        assertTrue(emi.contains("captureVanillaRecipe("));
        assertTrue(emi.contains("tianshuMenu, holder, sourceKey, recipeId, defaultAliases, machineIds"));
        assertFalse(emi.contains(
                "isSupportedCraftingRecipe(holder)) return"));
        assertTrue(context.contains("BuiltInRegistries.RECIPE_TYPE"));
        assertTrue(context.contains("fallbackSourceKey"));
        assertTrue(context.contains("ResourceLocation.tryParse(sourceKey)"));
        assertTrue(context.contains("sourceId.getNamespace()"));
        assertTrue(context.contains("holder.id().getNamespace()"));
        assertTrue(emi.contains("emiRecipe.getId().getNamespace()"));
        assertTrue(context.contains("WeakReference<TianshuPatternEncodingTermMenu>"));
        assertTrue(context.contains("String recipeId"));
        assertTrue(context.contains("beginEncoding("));
        assertTrue(context.contains("encodingAckReceived"));
        assertTrue(context.contains("isEncodingResultReady("));
        assertTrue(context.contains("ENCODING_RESULT_GRACE_TICKS"));
        assertFalse(context.contains("boundEncodedPattern"));
        assertFalse(context.contains("retainAfterEncodedSlotChange("));
        assertFalse(context.contains("hashItemAndComponents"));
        assertFalse(context.contains("Map<Integer, Component>"));
        assertFalse(transferButton.contains("@Accessor"));
        assertTrue(transferButton.contains("JeiRecipeTransferMetadata.withLayout("));
        assertTrue(jeiMetadata.contains("finally"));
        assertTrue(jeiMetadata.contains("getRecipeCategory()"));
        assertTrue(jeiMetadata.contains("getRecipeType()"));
        assertTrue(jeiMetadata.contains("getUid().toString()"));
        assertTrue(jeiMetadata.contains("package com.moakiee.ae2lt.client.compat;"));
        assertFalse(jeiMetadata.contains("package com.moakiee.ae2lt.mixin."));

        int jeiClear = jei.indexOf("TianshuRecipeTransferContext.clear(tianshuMenu)");
        assertTrue(jeiClear >= 0);
        assertTrue(jeiClear < jei.indexOf("ModList.get().isLoaded(\"emi\")"));
        assertTrue(jeiClear < jei.indexOf("TianshuEncodingMode.CLOSED_LOOP"));
        int emiClear = emi.indexOf("TianshuRecipeTransferContext.clear(tianshuMenu)");
        assertTrue(emiClear >= 0);
        assertTrue(emiClear < emi.indexOf("TianshuEncodingMode.CLOSED_LOOP"));
    }

    @Test
    void nonClosedLoopTransferredRecipesFeedTheProviderPicker() throws Exception {
        String picker = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuUploadTargetScreen.java"));
        String selection = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuUploadSourceSelection.java"));
        String context = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuRecipeTransferContext.java"));

        assertTrue(picker.contains("TianshuUploadSourceSelection.collect(uploadMenu)"));
        assertTrue(selection.contains("TianshuRecipeTransferContext.snapshotFor(menu)"));
        assertTrue(selection.contains("recipeContext.sourceKey()"));
        assertTrue(selection.contains("return Selection.EMPTY;"));
        assertFalse(selection.contains("PatternDetailsHelper.decodePattern"));
        assertFalse(selection.contains("getPrimaryOutput()"));
        assertFalse(selection.contains("key.getId().toString()"));
        assertFalse(context.contains("recipe.getType().toString()"));
        assertTrue(context.contains("metadata publication itself never starts encoding"));
    }

    @Test
    void altTransferEncodesOnlyAfterViewerSuccessAndDirectUploadHasASafeFallback()
            throws Exception {
        String jei = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/integration/jei/TianshuPatternTransferHandler.java"));
        String emi = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/emi/EmiEncodePatternTransferMixin.java"));
        String picker = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuUploadTargetScreen.java"));
        String matcher = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuUploadTargetMatcher.java"));
        String coordinator = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuDirectUploadClient.java"));
        String terminalScreen = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuPatternEncodingTermScreen.java"));
        String menu = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/menu/TianshuPatternEncodingTermMenu.java"));
        String transferButton = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/jei/"
                        + "JeiRecipeTransferButtonControllerMixin.java"));
        String context = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuRecipeTransferContext.java"));

        assertTrue(jei.contains("delegate.transferRecipe("));
        assertTrue(jei.contains("error == null"));
        assertTrue(jei.contains("TianshuRecipeTransferContext.completeTransfer("));
        assertTrue(context.contains("Screen.hasAltDown()"));
        assertTrue(context.contains("menu.encodeAndUploadDirectly()"));
        assertTrue(emi.contains("EmiRecipeTransferResultAccessor result"));
        assertTrue(emi.contains("result.ae2lt$canCraft()"));
        assertTrue(emi.contains("TianshuRecipeTransferContext.completeTransfer(tianshuMenu,"));
        assertTrue(emi.contains("currentScreen != EmiApi.getHandledScreen()"));
        assertTrue(emi.contains("TianshuDirectUploadClient.holdRecipeScreen("));
        assertTrue(picker.contains("directUploadRequested"));
        assertFalse(picker.contains("automaticCandidate"));
        assertFalse(picker.contains("tryDirectUpload"));
        assertTrue(matcher.contains("findUniqueCandidate"));
        assertTrue(coordinator.contains("TianshuUploadSourceSelection.collect(menu)"));
        assertTrue(coordinator.contains("selection.initialQuery()"));
        assertTrue(transferButton.contains("RecipeTransferButtonController"));
        assertTrue(transferButton.contains("TianshuDirectUploadClient.holdRecipeScreen"));
        assertTrue(transferButton.contains("original.call(recipesGui)"));
        assertTrue(coordinator.contains("hasTriggeredUploadAck()"));
        assertTrue(coordinator.contains("isEncodingResultReady(menu, stack)"));
        assertTrue(coordinator.contains("requestUploadTargetsAfterEncoding()"));
        assertTrue(coordinator.contains("hasFreshUploadTargetsAfterEncoding()"));
        assertTrue(coordinator.contains("recipeScreen.onClose()"));
        assertTrue(coordinator.contains("terminalScreen.openDirectUploadFallback()"));
        assertTrue(terminalScreen.contains("public boolean openDirectUploadFallback()"));
        assertTrue(terminalScreen.contains(
                "switchToScreen(new TianshuUploadTargetScreen<>(this, true))"));
        assertTrue(coordinator.contains("menu.uploadTianshuPatternToTarget(target.group(), true)"));
        assertTrue(picker.contains("\"ae2lt.tianshu.upload.success_target\""));
        assertTrue(coordinator.contains("\"ae2lt.tianshu.upload.success_target\""));
        assertTrue(coordinator.contains(
                "Component.translatable(\"ae2lt.tianshu.upload.failed\")"));
        assertTrue(coordinator.contains("displayClientMessage(result, false)"));

        int resultReady = coordinator.indexOf("isEncodingResultReady(menu, stack)");
        int targetRefresh = coordinator.indexOf("requestUploadTargetsAfterEncoding()");
        assertTrue(resultReady >= 0 && targetRefresh > resultReady);
        int emiEncode = emi.indexOf("TianshuRecipeTransferContext.completeTransfer(tianshuMenu,");
        int emiHold = emi.indexOf("TianshuDirectUploadClient.holdRecipeScreen(");
        assertTrue(emiEncode >= 0 && emiHold > emiEncode);
        int beginEncoding = menu.indexOf("private void beginClientEncoding(");
        int encodeServer = menu.indexOf("private void encodeServerWithOptions(", beginEncoding);
        assertTrue(beginEncoding >= 0 && encodeServer > beginEncoding);
        assertFalse(menu.substring(beginEncoding, encodeServer).contains("requestUploadTargets()"));
    }

    @Test
    void closedLoopTransfersMarkThePrimaryOutputAndImmediatelyStartDiscovery() throws Exception {
        String menu = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/menu/TianshuPatternEncodingTermMenu.java"));
        String jei = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/integration/jei/TianshuPatternTransferHandler.java"));
        String emi = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/emi/EmiEncodePatternTransferMixin.java"));

        assertTrue(menu.contains("markClosedLoopPrimaryOutput(ItemStack stack)"));
        assertTrue(menu.contains("closedLoopOutputSlots.getFirst()).setFilterTo(stack)"));
        assertTrue(jei.contains("RecipeIngredientRole.OUTPUT"));
        assertTrue(jei.contains("markClosedLoopPrimaryOutput(output)"));
        assertTrue(jei.contains("tianshuMenu.autoFillClosedLoop()"));
        assertTrue(jei.contains("implements IUniversalRecipeTransferHandler"));
        assertTrue(jei.contains("return null;"));
        assertTrue(emi.contains("EmiStackHelper.ofOutputs(emiRecipe)"));
        assertTrue(emi.contains("markClosedLoopPrimaryOutput("));
        assertTrue(emi.contains("tianshuMenu.autoFillClosedLoop()"));
        assertTrue(emi.contains("at = @At(\"RETURN\")"));
        assertTrue(emi.contains("setTianshuMode(TianshuEncodingMode.CLOSED_LOOP)"));
    }

    @Test
    void closedLoopMemberCopiesRenderAsTheirOwnSlotAmount() throws Exception {
        String screen = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuPatternEncodingTermScreen.java"));

        assertTrue(screen.contains("isClosedLoopMemberSlot(slot) && slot.hasItem()"));
        assertTrue(screen.contains("menu.closedLoopDraftSync.copies(slot.getContainerSlot())"));
        assertTrue(screen.contains("Long.toString(copies)"));
        assertTrue(screen.contains("LargeStackCountRenderer.renderTerminalLabel("));
    }

    @Test
    void providerPickerCyclesDefaultAliasValuesWithoutASeparateFilterMode() throws Exception {
        String picker = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuUploadTargetScreen.java"));

        assertTrue(picker.contains("sourceField.setText(aliasEditor ? \"\" : sourceKey)"));
        assertTrue(picker.contains("aliasField.setText(storedAlias)"));
        assertTrue(picker.contains("String source = sourceField.getValue().strip()"));
        assertTrue(picker.contains("String query = aliasField.getValue().strip()"));
        assertTrue(picker.contains("defaultAliases.get(defaultAliasIndex)"));
        assertTrue(picker.contains("findClosestUniqueAlias"));
        assertTrue(picker.contains("initialAliasSelectionPending"));
        assertTrue(picker.contains("storedAlias.isBlank()"));
        assertTrue(picker.contains("focusedIndex = -1;"));
        assertFalse(picker.contains("focusedIndex = filtered.isEmpty() ? -1 : 0;"));
        assertTrue(picker.contains("aliasField.addEventListener(UIEvents.MOUSE_WHEEL"));
        assertTrue(picker.contains("clearOnRightClick(aliasField)"));
        assertFalse(picker.contains("sourceField.setTextResponder"));
        assertFalse(picker.contains("recipeContext.queries()"));
        assertFalse(picker.contains("selectedQueryIndex"));
        assertFalse(picker.contains("selectedQuery()"));
        assertFalse(picker.contains("rebuildCandidateTooltip"));
    }

    @Test
    void adaptedSourceNoticeAndLicenseArePackaged() throws Exception {
        String notice = Files.readString(Path.of("THIRD_PARTY_NOTICES.md"));
        String build = Files.readString(Path.of("build.gradle"));

        assertTrue(notice.contains("ExtendedAE Plus [ClientPlus]"));
        assertTrue(notice.contains("07f8373c590c0c6d845f794e7c25090e5ef5703e"));
        assertTrue(notice.contains("GNU Lesser General Public License version 3"));
        assertTrue(build.contains("from('LICENSE')"));
        assertTrue(build.contains("from('THIRD_PARTY_NOTICES.md')"));
    }
}
