package com.moakiee.ae2lt.integration.jei;

import java.util.Collection;
import java.util.List;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.RemoteDeviceMenuNavigation;
import com.moakiee.ae2lt.compat.OptionalIntegrationGuard;
import com.moakiee.ae2lt.blockentity.CrystalCatalyzerBlockEntity;
import com.moakiee.ae2lt.blockentity.LightningAssemblyChamberBlockEntity;
import com.moakiee.ae2lt.blockentity.LightningSimulationChamberBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadProcessingFactoryBlockEntity;
import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.moakiee.ae2lt.blockentity.TeslaCoilBlockEntity;
import com.moakiee.ae2lt.integration.jei.category.ArcProcessingCategory;
import com.moakiee.ae2lt.integration.jei.category.CrystalCatalyzerCategory;
import com.moakiee.ae2lt.integration.jei.category.FirmamentConversionCategory;
import com.moakiee.ae2lt.integration.jei.category.LargeOverloadFactoryCategory;
import com.moakiee.ae2lt.integration.jei.category.LightningAssemblyCategory;
import com.moakiee.ae2lt.integration.jei.category.LightningSimulationCategory;
import com.moakiee.ae2lt.integration.jei.category.LightningStrikeCategory;
import com.moakiee.ae2lt.integration.jei.category.LightningTransformCategory;
import com.moakiee.ae2lt.integration.jei.category.MultiblockStructureCategory;
import com.moakiee.ae2lt.integration.jei.category.OverloadGrowthCategory;
import com.moakiee.ae2lt.integration.jei.category.OverloadProcessingCategory;
import com.moakiee.ae2lt.integration.jei.category.TeslaCoilCategory;
import com.moakiee.ae2lt.integration.jei.compat.ae2jeiintegration.AE2JeiIntegrationCompat;
import com.moakiee.ae2lt.integration.jei.compat.AdvancedAeFactoryJeiCompat;
import com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipes;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRegistration;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;
import com.moakiee.ae2lt.registry.ModBlocks;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGlobalGuiHandler;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.fml.ModList;
import tamaized.ae2jeiintegration.integration.modules.jei.transfer.EncodePatternTransferHandler;

@JeiPlugin
public class JEIPlugin implements IModPlugin {
    private static final OptionalIntegrationGuard ADVANCED_AE_FACTORY =
            new OptionalIntegrationGuard("AdvancedAE factory JEI integration");
    private static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "jei_plugin");
    private static final String AE2_JEI_INTEGRATION_MODID = "ae2jeiintegration";
    private static final String EMI_MODID = "emi";
    private static mezz.jei.api.recipe.transfer.IUniversalRecipeTransferHandler<TianshuPatternEncodingTermMenu>
            processingPatternTransfer;

    /** The same cosmetic blue-slot feedback used by this terminal's ordinary processing handler. */
    public static mezz.jei.api.recipe.transfer.IRecipeTransferError processingPatternFeedback(
            TianshuPatternEncodingTermMenu menu, Object recipe,
            mezz.jei.api.gui.ingredient.IRecipeSlotsView slots,
            net.minecraft.world.entity.player.Player player, boolean maxTransfer) {
        return processingPatternTransfer == null ? null
                : processingPatternTransfer.transferRecipe(menu, recipe, slots, player, maxTransfer, false);
    }

    public JEIPlugin() {
        if (ModList.get().isLoaded(AE2_JEI_INTEGRATION_MODID)) {
            AE2JeiIntegrationCompat.registerConverter();
        }
    }

    @Override
    public ResourceLocation getPluginUid() {
        return ID;
    }

    @Override
    public void onRuntimeAvailable(mezz.jei.api.runtime.IJeiRuntime runtime) {
        JeiBookmarkAccessImpl.setRuntime(runtime);
        com.moakiee.ae2lt.client.compat.JeiRecipeTransferMetadata.setRuntime(runtime);
    }

    @Override
    public void onRuntimeUnavailable() {
        JeiBookmarkAccessImpl.clearRuntime();
        com.moakiee.ae2lt.client.compat.JeiRecipeTransferMetadata.setRuntime(null);
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var guiHelper = registration.getJeiHelpers().getGuiHelper();
        var ingredientManager = registration.getJeiHelpers().getIngredientManager();
        registration.addRecipeCategories(
                new OverloadGrowthCategory(guiHelper),
                new LightningAssemblyCategory(guiHelper),
                new LightningSimulationCategory(guiHelper),
                new LightningTransformCategory(guiHelper),
                new LightningStrikeCategory(guiHelper),
                new OverloadProcessingCategory(guiHelper),
                new TeslaCoilCategory(guiHelper),
                new CrystalCatalyzerCategory(guiHelper),
                new FirmamentConversionCategory(guiHelper),
                new LargeOverloadFactoryCategory(guiHelper, ingredientManager),
                new ArcProcessingCategory(guiHelper));
        // EMI has a native adapter for this highly interactive page. Avoid also feeding
        // the JEI version through EMI's JEI bridge when both viewers are installed.
        if (!isEmiLoaded()) {
            registration.addRecipeCategories(new MultiblockStructureCategory(guiHelper));
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(OverloadGrowthCategory.TYPE, List.of(OverloadGrowthCategory.Page.values()));
        registration.addRecipes(TeslaCoilCategory.TYPE, List.of(TeslaCoilCategory.Page.values()));
        if (!isEmiLoaded()) {
            registration.addRecipes(MultiblockStructureCategory.TYPE, MultiblockStructureRecipes.all());
        }

        var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }

        registration.addRecipes(
                CrystalCatalyzerCategory.TYPE,
                level.getRecipeManager()
                        .getAllRecipesFor(com.moakiee.ae2lt.registry.ModRecipeTypes.CRYSTAL_CATALYZER_TYPE.get())
                        .stream()
                        .map(RecipeHolder::value)
                        .filter(recipe -> !recipe.getOutputTemplate().isEmpty())
                        .toList());
        registration.addRecipes(
                LightningAssemblyCategory.TYPE,
                level.getRecipeManager()
                        .getAllRecipesFor(com.moakiee.ae2lt.registry.ModRecipeTypes.LIGHTNING_ASSEMBLY_TYPE.get())
                        .stream()
                        .map(RecipeHolder::value)
                        .toList());
        registration.addRecipes(
                LightningSimulationCategory.TYPE,
                level.getRecipeManager()
                        .getAllRecipesFor(com.moakiee.ae2lt.registry.ModRecipeTypes.LIGHTNING_SIMULATION_TYPE.get())
                        .stream()
                        .map(RecipeHolder::value)
                        .toList());
        registration.addRecipes(
                LightningTransformCategory.TYPE,
                level.getRecipeManager()
                        .getAllRecipesFor(com.moakiee.ae2lt.registry.ModRecipeTypes.LIGHTNING_TRANSFORM_TYPE.get())
                        .stream()
                        .map(RecipeHolder::value)
                        .toList());
        registration.addRecipes(
                LightningStrikeCategory.TYPE,
                level.getRecipeManager()
                        .getAllRecipesFor(com.moakiee.ae2lt.registry.ModRecipeTypes.LIGHTNING_STRIKE_TYPE.get())
                        .stream()
                        .map(RecipeHolder::value)
                        .toList());
        registration.addRecipes(
                OverloadProcessingCategory.TYPE,
                com.moakiee.ae2lt.machine.overloadfactory.recipe.OverloadProcessingRecipeCatalog
                        .displayRecipes(level.getRecipeManager())
                        .stream()
                        .map(RecipeHolder::value)
                        .toList());
        registration.addRecipes(
                FirmamentConversionCategory.TYPE,
                level.getRecipeManager()
                        .getAllRecipesFor(com.moakiee.ae2lt.registry.ModRecipeTypes.FIRMAMENT_CONVERSION_TYPE.get())
                        .stream()
                        .map(RecipeHolder::value)
                        .toList());
        registration.addRecipes(
                LargeOverloadFactoryCategory.TYPE,
                LargeFactoryDisplayRecipes.collect(level.getRecipeManager()));
        registration.addRecipes(
                ArcProcessingCategory.TYPE,
                level.getRecipeManager()
                        .getAllRecipesFor(com.moakiee.ae2lt.registry.ModRecipeTypes.ARC_PROCESSING_TYPE.get())
                        .stream()
                        .map(RecipeHolder::value)
                        .toList());
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(ModBlocks.LIGHTNING_ASSEMBLY_CHAMBER.toStack(), LightningAssemblyCategory.TYPE);
        registration.addRecipeCatalyst(ModBlocks.LIGHTNING_SIMULATION_CHAMBER.toStack(), LightningSimulationCategory.TYPE);
        registration.addRecipeCatalyst(ModBlocks.OVERLOAD_PROCESSING_FACTORY.toStack(), OverloadProcessingCategory.TYPE);
        if (ModList.get().isLoaded("advanced_ae")) {
            ADVANCED_AE_FACTORY.run(() -> AdvancedAeFactoryJeiCompat.registerCatalyst(registration));
        }
        registration.addRecipeCatalyst(ModBlocks.TESLA_COIL.toStack(), TeslaCoilCategory.TYPE);
        registration.addRecipeCatalyst(ModBlocks.CRYSTAL_CATALYZER.toStack(), CrystalCatalyzerCategory.TYPE);

        registration.addRecipeCatalyst(ModBlocks.FIRMAMENT_CONVERSION_CORE.toStack(), FirmamentConversionCategory.TYPE);
        registration.addRecipeCatalyst(
                new net.minecraft.world.item.ItemStack(LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER)),
                LargeOverloadFactoryCategory.TYPE);
        registration.addRecipeCatalyst(
                new net.minecraft.world.item.ItemStack(com.moakiee.ae2lt.arc.ArcRegistration.ARC_DISCHARGER.get()),
                ArcProcessingCategory.TYPE);
        registration.addRecipeCatalyst(
                new net.minecraft.world.item.ItemStack(com.moakiee.ae2lt.arc.ArcRegistration.ARC_ANALYZER.get()),
                ArcProcessingCategory.TYPE);
        if (!isEmiLoaded()) {
            registration.addRecipeCatalyst(
                    ModBlocks.MATTER_WARPING_MATRIX_CONTROLLER.toStack(),
                    MultiblockStructureCategory.TYPE);
            registration.addRecipeCatalyst(
                    ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.toStack(),
                    MultiblockStructureCategory.TYPE);
            registration.addRecipeCatalyst(
                    new net.minecraft.world.item.ItemStack(LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER)),
                    MultiblockStructureCategory.TYPE);
        }
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        processingPatternTransfer = null;
        registration.addUniversalRecipeTransferHandler(new TianshuCraftingTransferHandler<>(
                com.moakiee.ae2lt.menu.TianshuCraftingTermMenu.class, com.moakiee.ae2lt.menu.TianshuCraftingTermMenu.TYPE,
                registration.getTransferHelper()));
        registration.addUniversalRecipeTransferHandler(new TianshuCraftingTransferHandler<>(
                com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu.class, com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu.TYPE,
                registration.getTransferHelper()));
        if (ModList.get().isLoaded("ae2wtlib")) {
            // JEI matches the concrete menu class, not its superclass. The enhanced host shares
            // the base wireless MenuType; its exact class is sufficient for this registration.
            registration.addUniversalRecipeTransferHandler(new TianshuCraftingTransferHandler<>(
                    com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.class,
                    null, registration.getTransferHelper()));
        }
        if (!ModList.get().isLoaded(AE2_JEI_INTEGRATION_MODID)) {
            return;
        }
        var helper = registration.getTransferHelper();

        var visibility = registration.getJeiHelpers().getIngredientVisibility();
        processingPatternTransfer = new TianshuPatternTransferHandler<>(new EncodePatternTransferHandler<>(
                TianshuPatternEncodingTermMenu.TYPE,
                TianshuPatternEncodingTermMenu.class,
                helper,
                visibility));
        registration.addUniversalRecipeTransferHandler(processingPatternTransfer);
        registration.addUniversalRecipeTransferHandler(new TianshuPatternTransferHandler<>(new EncodePatternTransferHandler<>(
                TianshuWirelessPatternEncodingTermMenu.TYPE,
                TianshuWirelessPatternEncodingTermMenu.class,
                helper,
                visibility)));

    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGlobalGuiHandler(new IGlobalGuiHandler() {
            @Override
            public List<Rect2i> getGuiExtraAreas() {
                return RemoteDeviceMenuNavigation.extraAreas(Minecraft.getInstance().screen);
            }
        });
        registration.addGhostIngredientHandler(com.moakiee.ae2lt.client.tianshu.TianshuCraftingTermScreen.class,
                new TianshuCraftingGhostHandler());
        registration.addGuiScreenHandler(com.moakiee.ae2lt.client.tianshu.SmartFilterSamplePanel.class,
                SmartFilterGhostHandler::layout);
        registration.addGhostIngredientHandler(com.moakiee.ae2lt.client.tianshu.SmartFilterSamplePanel.class,
                new SmartFilterGhostHandler());
        RecipeType<?>[] factoryTypes = {OverloadProcessingCategory.TYPE};
        if (ModList.get().isLoaded("advanced_ae")) {
            factoryTypes = ADVANCED_AE_FACTORY.get(() -> new RecipeType<?>[] {
                    OverloadProcessingCategory.TYPE, AdvancedAeFactoryJeiCompat.recipeType()}, factoryTypes);
        }
        var nativeFactoryTypes = factoryTypes;
        registration.addGuiContainerHandler(ModularUIContainerScreen.class,
                new IGuiContainerHandler<ModularUIContainerScreen>() {
                    @Override
                    public Collection<IGuiClickableArea> getGuiClickableAreas(
                            ModularUIContainerScreen screen, double mouseX, double mouseY) {
                        if (screen.getMenu().uiHolder instanceof BlockUIMenuType.BlockUIHolder holder) {
                            var host = holder.player.level().getBlockEntity(holder.pos);
                            if (host instanceof CrystalCatalyzerBlockEntity) {
                                return List.of(IGuiClickableArea.createBasic(74, 33, 35, 10, CrystalCatalyzerCategory.TYPE));
                            }
                            if (host instanceof OverloadProcessingFactoryBlockEntity) {
                                return List.of(IGuiClickableArea.createBasic(84, 46, 31, 10, nativeFactoryTypes));
                            }
                            if (host instanceof TeslaCoilBlockEntity) {
                                return List.of(IGuiClickableArea.createBasic(43, 22, 36, 40, TeslaCoilCategory.TYPE));
                            }
                            if (host instanceof LightningSimulationChamberBlockEntity) {
                                return List.of(IGuiClickableArea.createBasic(82, 25, 35, 46, LightningSimulationCategory.TYPE));
                            }
                            if (host instanceof LightningAssemblyChamberBlockEntity) {
                                return List.of(IGuiClickableArea.createBasic(83, 22, 42, 46, LightningAssemblyCategory.TYPE));
                            }
                        }
                        return List.of();
                    }
                });
    }

    private static boolean isEmiLoaded() {
        return ModList.get().isLoaded(EMI_MODID);
    }
}
