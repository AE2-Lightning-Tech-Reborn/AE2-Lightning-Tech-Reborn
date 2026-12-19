package com.moakiee.ae2lt.integration.jei.category;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import com.moakiee.ae2lt.integration.jei.compat.ae2jeiintegration.AE2JeiIntegrationCompat;
import com.moakiee.ae2lt.integration.recipeviewer.LargeFactoryDisplayRecipe;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRegistration;
import com.moakiee.ae2lt.me.key.LightningKey;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IIngredientAcceptor;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IIngredientManager;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;

/** Unified JEI recipe page for all recipes executable by the Large Overload Processing Factory. */
public final class LargeOverloadFactoryCategory implements IRecipeCategory<LargeFactoryDisplayRecipe> {
    public static final RecipeType<LargeFactoryDisplayRecipe> TYPE =
            RecipeType.create(AE2LightningTech.MODID, "large_overload_factory", LargeFactoryDisplayRecipe.class);

    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/large_overload_factory_jei.png");
    public static final int TEXTURE_SIZE = 256;

    public static final int WIDTH = 168;
    public static final int HEIGHT = 96;
    private static final int INPUT_START_X = 9;
    private static final int INPUT_START_Y = 6;
    private static final int SLOT_SPACING = 18;
    private static final int MAX_VISIBLE_INPUTS = 9;
    private static final int MAX_VISIBLE_OUTPUTS = 4;

    private static final int PROGRESS_X = 75;
    private static final int PROGRESS_Y = 27;
    private static final int PROGRESS_W = 36;
    private static final int PROGRESS_H = 10;
    private static final long PROGRESS_CYCLE_MS = 2_000L;

    private static final int CATALYST_FRAME_X = 82;
    private static final int CATALYST_FRAME_Y = 3;
    private static final int CATALYST_SLOT_X = 85;
    private static final int CATALYST_SLOT_Y = 6;

    private static final int CORE_FRAME_X = 82;
    private static final int CORE_FRAME_Y = 34;
    private static final int CORE_SLOT_X = 85;
    private static final int CORE_SLOT_Y = 42;

    private static final int SINGLE_OUTPUT_FRAME_X = 127;
    private static final int SINGLE_OUTPUT_FRAME_Y = 20;
    private static final int SINGLE_OUTPUT_SLOT_X = 131;
    private static final int SINGLE_OUTPUT_SLOT_Y = 24;

    private static final int MULTI_OUTPUT_FRAME_X = 122;
    private static final int MULTI_OUTPUT_FRAME_Y = 12;
    private static final int MULTI_OUTPUT_SLOT_X = 125;
    private static final int MULTI_OUTPUT_SLOT_Y = 15;

    private static final int ENERGY_TEXT_Y = 68;
    private static final int LIGHTNING_TEXT_Y = 79;
    private static final String AE2_JEI_INTEGRATION_MODID = "ae2jeiintegration";

    private final IDrawable icon;
    private final IIngredientManager ingredientManager;

    public LargeOverloadFactoryCategory(IGuiHelper guiHelper, IIngredientManager ingredientManager) {
        this.icon = guiHelper.createDrawableItemStack(
                new ItemStack(LargeFactoryRegistration.block(LargeFactoryComponent.CONTROLLER)));
        this.ingredientManager = ingredientManager;
    }

    @Override
    public RecipeType<LargeFactoryDisplayRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.ae2lt.large_overload_factory.title");
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, LargeFactoryDisplayRecipe recipe, IFocusGroup focuses) {
        var inputs = recipe.inputs();
        for (int i = 0; i < inputs.size(); i++) {
            var input = inputs.get(i);
            if (i < MAX_VISIBLE_INPUTS) {
                int x = INPUT_START_X + (i % 3) * SLOT_SPACING;
                int y = INPUT_START_Y + (i / 3) * SLOT_SPACING;
                var slot = builder.addSlot(RecipeIngredientRole.INPUT, x, y);
                populateVisibleSlot(slot, input.keys(), input.amount());
            } else {
                var hidden = builder.addInvisibleIngredients(RecipeIngredientRole.INPUT);
                populateHiddenIngredients(hidden, input.keys(), input.amount());
            }
        }

        if (!recipe.catalysts().isEmpty()) {
            builder.addSlot(RecipeIngredientRole.CATALYST, CATALYST_SLOT_X, CATALYST_SLOT_Y)
                    .addItemStacks(recipe.catalysts())
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                            Component.translatable("jei.ae2lt.large_overload_factory.crystal_hatch_catalyst")
                                    .withStyle(ChatFormatting.GRAY)));
        }

        if (!recipe.requiredCore().isEmpty()) {
            var hintKey = recipe.isFirmament()
                    ? "jei.ae2lt.large_overload_factory.firmament_core"
                    : "jei.ae2lt.large_overload_factory.core_required";
            builder.addSlot(RecipeIngredientRole.CATALYST, CORE_SLOT_X, CORE_SLOT_Y)
                    .addItemStack(recipe.requiredCore())
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                            Component.translatable(hintKey).withStyle(ChatFormatting.AQUA)));
        }

        var outputs = recipe.outputs();
        boolean multi = outputs.size() > 1;
        for (int i = 0; i < outputs.size(); i++) {
            var output = outputs.get(i);
            if (i < MAX_VISIBLE_OUTPUTS) {
                int x = multi ? MULTI_OUTPUT_SLOT_X + (i % 2) * SLOT_SPACING : SINGLE_OUTPUT_SLOT_X;
                int y = multi ? MULTI_OUTPUT_SLOT_Y + (i / 2) * SLOT_SPACING : SINGLE_OUTPUT_SLOT_Y;
                var slot = builder.addSlot(RecipeIngredientRole.OUTPUT, x, y);
                populateVisibleSlot(slot, List.of(output.key()), output.amount());
            } else {
                var hidden = builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT);
                populateHiddenIngredients(hidden, List.of(output.key()), output.amount());
            }
        }
    }

    private void populateVisibleSlot(IRecipeSlotBuilder slot, List<AEKey> keys, long amount) {
        var itemStacks = new ArrayList<ItemStack>();
        var fluidStacks = new ArrayList<FluidStack>();
        var wrappedStacks = new ArrayList<ItemStack>();
        var convertedGroups = new LinkedHashMap<IIngredientType<?>, ConvertedGroup<?>>();
        boolean ae2JeiLoaded = ModList.get().isLoaded(AE2_JEI_INTEGRATION_MODID);

        for (var key : keys) {
            if (key instanceof AEItemKey itemKey) {
                var stack = itemKey.toStack(clampInt(amount));
                if (!stack.isEmpty()) itemStacks.add(stack);
            } else if (key instanceof AEFluidKey fluidKey) {
                var stack = fluidKey.toStack(clampInt(amount));
                if (!stack.isEmpty()) fluidStacks.add(stack);
            } else {
                var converted = ae2JeiLoaded
                        ? AE2JeiIntegrationCompat.convertGenericStack(new GenericStack(key, amount))
                        : null;
                if (converted != null) {
                    addToConvertedGroup(convertedGroups, converted, key);
                } else {
                    var wrapped = GenericStack.wrapInItemStack(key, amount);
                    if (!wrapped.isEmpty()) wrappedStacks.add(wrapped);
                }
            }
        }

        if (!itemStacks.isEmpty()) {
            slot.setCustomRenderer(VanillaTypes.ITEM_STACK, new ItemAmountRenderer(amount))
                    .addItemStacks(itemStacks)
                    .addRichTooltipCallback((view, tooltip) ->
                            LargeStackCountRenderer.appendCountTooltip(tooltip, amount));
        }
        if (!fluidStacks.isEmpty()) {
            var fluidDelegate = ingredientManager.getIngredientRenderer(NeoForgeTypes.FLUID_STACK);
            var fallbackKey = AEFluidKey.of(fluidStacks.getFirst());
            slot.setCustomRenderer(
                            NeoForgeTypes.FLUID_STACK,
                            new AEKeyJeiRenderer<>(fluidDelegate, AEFluidKey::of, fallbackKey, amount))
                    .addIngredients(NeoForgeTypes.FLUID_STACK, fluidStacks);
        }
        for (var group : convertedGroups.values()) {
            bindConvertedGroup(slot, group, amount);
        }
        if (!wrappedStacks.isEmpty() && itemStacks.isEmpty()) {
            slot.setCustomRenderer(VanillaTypes.ITEM_STACK, new WrappedAEKeyRenderer(keys.getFirst(), amount))
                    .addItemStacks(wrappedStacks);
        }
    }

    private void populateHiddenIngredients(IIngredientAcceptor<?> acceptor, List<AEKey> keys, long amount) {
        var itemStacks = new ArrayList<ItemStack>();
        var fluidStacks = new ArrayList<FluidStack>();
        var convertedGroups = new LinkedHashMap<IIngredientType<?>, ConvertedGroup<?>>();
        boolean ae2JeiLoaded = ModList.get().isLoaded(AE2_JEI_INTEGRATION_MODID);

        for (var key : keys) {
            if (key instanceof AEItemKey itemKey) {
                var stack = itemKey.toStack(clampInt(amount));
                if (!stack.isEmpty()) itemStacks.add(stack);
            } else if (key instanceof AEFluidKey fluidKey) {
                var stack = fluidKey.toStack(clampInt(amount));
                if (!stack.isEmpty()) fluidStacks.add(stack);
            } else if (ae2JeiLoaded) {
                var converted = AE2JeiIntegrationCompat.convertGenericStack(new GenericStack(key, amount));
                if (converted != null) {
                    addToConvertedGroup(convertedGroups, converted, key);
                }
            }
        }

        if (!itemStacks.isEmpty()) acceptor.addItemStacks(itemStacks);
        if (!fluidStacks.isEmpty()) acceptor.addIngredients(NeoForgeTypes.FLUID_STACK, fluidStacks);
        for (var group : convertedGroups.values()) {
            addConvertedGroupToAcceptor(acceptor, group);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> void addToConvertedGroup(
            LinkedHashMap<IIngredientType<?>, ConvertedGroup<?>> groups,
            AE2JeiIntegrationCompat.ConvertedIngredient<T> converted,
            AEKey fallbackKey) {
        var group = (ConvertedGroup<T>) groups.computeIfAbsent(
                converted.type(),
                ignored -> new ConvertedGroup<>(converted.type(), converted.keyResolver(), fallbackKey));
        group.ingredients.add(converted.ingredient());
    }

    private <T> void bindConvertedGroup(IRecipeSlotBuilder slot, ConvertedGroup<T> group, long amount) {
        var delegate = ingredientManager.getIngredientRenderer(group.type);
        slot.setCustomRenderer(
                        group.type,
                        new AEKeyJeiRenderer<>(delegate, group.keyResolver, group.fallbackKey, amount))
                .addIngredients(group.type, group.ingredients);
    }

    private static <T> void addConvertedGroupToAcceptor(IIngredientAcceptor<?> acceptor, ConvertedGroup<T> group) {
        acceptor.addIngredients(group.type, group.ingredients);
    }

    private static final class ConvertedGroup<T> {
        final IIngredientType<T> type;
        final Function<T, @Nullable AEKey> keyResolver;
        final AEKey fallbackKey;
        final List<T> ingredients = new ArrayList<>();

        ConvertedGroup(IIngredientType<T> type, Function<T, @Nullable AEKey> keyResolver, AEKey fallbackKey) {
            this.type = type;
            this.keyResolver = keyResolver;
            this.fallbackKey = fallbackKey;
        }
    }

    private static final class ItemAmountRenderer implements IIngredientRenderer<ItemStack> {
        private final long amount;

        ItemAmountRenderer(long amount) {
            this.amount = amount;
        }

        @Override
        public void render(GuiGraphics guiGraphics, ItemStack ingredient) {
            render(guiGraphics, ingredient, 0, 0);
        }

        @Override
        public void render(GuiGraphics guiGraphics, ItemStack ingredient, int posX, int posY) {
            if (ingredient == null || ingredient.isEmpty()) return;
            guiGraphics.renderFakeItem(ingredient, posX, posY);
            LargeStackCountRenderer.renderCountAt(
                    guiGraphics, getFontRenderer(Minecraft.getInstance(), ingredient), posX, posY, amount);
        }

        @Override
        @SuppressWarnings("removal")
        public List<Component> getTooltip(ItemStack ingredient, TooltipFlag tooltipFlag) {
            var minecraft = Minecraft.getInstance();
            return ingredient.getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, tooltipFlag);
        }

        @Override
        public Font getFontRenderer(Minecraft minecraft, ItemStack ingredient) {
            return minecraft.font;
        }
    }

    private static final class AEKeyJeiRenderer<T> implements IIngredientRenderer<T> {
        private final IIngredientRenderer<T> delegate;
        private final Function<T, @Nullable AEKey> keyResolver;
        private final AEKey fallbackKey;
        private final long amount;

        AEKeyJeiRenderer(
                IIngredientRenderer<T> delegate,
                Function<T, @Nullable AEKey> keyResolver,
                AEKey fallbackKey,
                long amount) {
            this.delegate = delegate;
            this.keyResolver = keyResolver;
            this.fallbackKey = fallbackKey;
            this.amount = amount;
        }

        private AEKey resolveKey(T ingredient) {
            var resolved = keyResolver.apply(ingredient);
            return resolved != null ? resolved : fallbackKey;
        }

        @Override
        public void render(GuiGraphics guiGraphics, T ingredient) {
            render(guiGraphics, ingredient, 0, 0);
        }

        @Override
        public void render(GuiGraphics guiGraphics, T ingredient, int posX, int posY) {
            var minecraft = Minecraft.getInstance();
            var key = resolveKey(ingredient);
            AEKeyRendering.drawInGui(minecraft, guiGraphics, posX, posY, key);
            LargeStackCountRenderer.renderAmountAt(
                    guiGraphics, delegate.getFontRenderer(minecraft, ingredient), posX, posY, key, amount);
        }

        @Override
        @SuppressWarnings("removal")
        public List<Component> getTooltip(T ingredient, TooltipFlag tooltipFlag) {
            var lines = new ArrayList<>(delegate.getTooltip(ingredient, tooltipFlag));
            var key = resolveKey(ingredient);
            lines.add(Component.translatable("ae2lt.gui.slot_count", key.formatAmount(amount, AmountFormat.FULL))
                    .withStyle(ChatFormatting.GRAY));
            return lines;
        }

        @Override
        public void getTooltip(ITooltipBuilder tooltip, T ingredient, TooltipFlag tooltipFlag) {
            delegate.getTooltip(tooltip, ingredient, tooltipFlag);
            var key = resolveKey(ingredient);
            tooltip.add(Component.translatable("ae2lt.gui.slot_count", key.formatAmount(amount, AmountFormat.FULL))
                    .withStyle(ChatFormatting.GRAY));
        }

        @Override
        public Font getFontRenderer(Minecraft minecraft, T ingredient) {
            return delegate.getFontRenderer(minecraft, ingredient);
        }
    }

    private static final class WrappedAEKeyRenderer implements IIngredientRenderer<ItemStack> {
        private final AEKey fallbackKey;
        private final long amount;

        WrappedAEKeyRenderer(AEKey fallbackKey, long amount) {
            this.fallbackKey = fallbackKey;
            this.amount = amount;
        }

        private AEKey resolveKey(ItemStack ingredient) {
            var unwrapped = GenericStack.unwrapItemStack(ingredient);
            return unwrapped != null ? unwrapped.what() : fallbackKey;
        }

        @Override
        public void render(GuiGraphics guiGraphics, ItemStack ingredient) {
            render(guiGraphics, ingredient, 0, 0);
        }

        @Override
        public void render(GuiGraphics guiGraphics, ItemStack ingredient, int posX, int posY) {
            var minecraft = Minecraft.getInstance();
            var key = resolveKey(ingredient);
            AEKeyRendering.drawInGui(minecraft, guiGraphics, posX, posY, key);
            LargeStackCountRenderer.renderAmountAt(guiGraphics, minecraft.font, posX, posY, key, amount);
        }

        @Override
        @SuppressWarnings("removal")
        public List<Component> getTooltip(ItemStack ingredient, TooltipFlag tooltipFlag) {
            var key = resolveKey(ingredient);
            var lines = new ArrayList<>(AEKeyRendering.getTooltip(key));
            lines.add(Component.translatable("ae2lt.gui.slot_count", key.formatAmount(amount, AmountFormat.FULL))
                    .withStyle(ChatFormatting.GRAY));
            return lines;
        }

        @Override
        public void getTooltip(ITooltipBuilder tooltip, ItemStack ingredient, TooltipFlag tooltipFlag) {
            var key = resolveKey(ingredient);
            tooltip.addAll(AEKeyRendering.getTooltip(key));
            tooltip.add(Component.translatable("ae2lt.gui.slot_count", key.formatAmount(amount, AmountFormat.FULL))
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public void draw(
            LargeFactoryDisplayRecipe recipe,
            IRecipeSlotsView recipeSlotsView,
            GuiGraphics guiGraphics,
            double mouseX,
            double mouseY) {
        // AE2-styled base panel.
        guiGraphics.blit(TEXTURE, 0, 0, 0, 0, WIDTH, HEIGHT, TEXTURE_SIZE, TEXTURE_SIZE);

        // Optional hanging slots & single/multi output frames.
        if (!recipe.catalysts().isEmpty()) {
            guiGraphics.blit(TEXTURE, CATALYST_FRAME_X, CATALYST_FRAME_Y, 176, 43, 22, 27, TEXTURE_SIZE, TEXTURE_SIZE);
        }
        if (!recipe.requiredCore().isEmpty()) {
            guiGraphics.blit(TEXTURE, CORE_FRAME_X, CORE_FRAME_Y, 176, 14, 22, 27, TEXTURE_SIZE, TEXTURE_SIZE);
        }
        if (recipe.outputs().size() > 1) {
            guiGraphics.blit(TEXTURE, MULTI_OUTPUT_FRAME_X, MULTI_OUTPUT_FRAME_Y, 176, 98, 40, 40,
                    TEXTURE_SIZE, TEXTURE_SIZE);
        } else {
            guiGraphics.blit(TEXTURE, SINGLE_OUTPUT_FRAME_X, SINGLE_OUTPUT_FRAME_Y, 176, 72, 24, 24,
                    TEXTURE_SIZE, TEXTURE_SIZE);
        }

        // Animated progress arrow fill.
        float progress = (Util.getMillis() % PROGRESS_CYCLE_MS) / (float) PROGRESS_CYCLE_MS;
        int fillWidth = Mth.clamp(Math.round(progress * PROGRESS_W), 0, PROGRESS_W);
        if (fillWidth > 0) {
            guiGraphics.blit(TEXTURE, PROGRESS_X, PROGRESS_Y, 176, 0, fillWidth, PROGRESS_H,
                    TEXTURE_SIZE, TEXTURE_SIZE);
        }

        var font = Minecraft.getInstance().font;
        var style = AE2GuiPalette.common();
        int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        int badgeColor = AE2GuiPalette.accent(style, 0xFF2A5B84);
        if (recipe.inputs().size() > MAX_VISIBLE_INPUTS) {
            String badge = "+" + (recipe.inputs().size() - MAX_VISIBLE_INPUTS);
            guiGraphics.drawString(font, badge, 66, 52, badgeColor, false);
        }
        if (recipe.outputs().size() > MAX_VISIBLE_OUTPUTS) {
            String badge = "+" + (recipe.outputs().size() - MAX_VISIBLE_OUTPUTS);
            guiGraphics.drawString(font, badge, 142 - font.width(badge) / 2, 54, badgeColor, false);
        }

        Component energyText = Component.translatable(
                "jei.ae2lt.overload_processing.energy", compactEnergy(recipe.energy()));
        guiGraphics.drawString(font, energyText, (WIDTH - font.width(energyText)) / 2, ENERGY_TEXT_Y, textColor, false);

        Component lightningText = lightningText(recipe);
        guiGraphics.drawString(font, lightningText, (WIDTH - font.width(lightningText)) / 2, LIGHTNING_TEXT_Y, textColor, false);
    }

    @Override
    public void getTooltip(
            ITooltipBuilder tooltip,
            LargeFactoryDisplayRecipe recipe,
            IRecipeSlotsView recipeSlotsView,
            double mouseX,
            double mouseY) {
        if (recipe.inputs().size() > MAX_VISIBLE_INPUTS && mouseX >= 64 && mouseX <= 81 && mouseY >= 49 && mouseY <= 62) {
            tooltip.add(Component.translatable("jei.ae2lt.large_overload_factory.extra_inputs",
                    recipe.inputs().size() - MAX_VISIBLE_INPUTS).withStyle(ChatFormatting.AQUA));
            for (int i = MAX_VISIBLE_INPUTS; i < recipe.inputs().size(); i++) {
                var input = recipe.inputs().get(i);
                tooltip.add(describeKey(input.keys().getFirst(), input.amount()));
            }
        } else if (recipe.outputs().size() > MAX_VISIBLE_OUTPUTS && mouseX >= 122 && mouseX <= 162 && mouseY >= 52 && mouseY <= 63) {
            tooltip.add(Component.translatable("jei.ae2lt.large_overload_factory.extra_outputs",
                    recipe.outputs().size() - MAX_VISIBLE_OUTPUTS).withStyle(ChatFormatting.AQUA));
            for (int i = MAX_VISIBLE_OUTPUTS; i < recipe.outputs().size(); i++) {
                var output = recipe.outputs().get(i);
                tooltip.add(describeKey(output.key(), output.amount()));
            }
        }
    }

    private static Component describeKey(AEKey key, long amount) {
        String amountText = key instanceof AEItemKey
                ? "×" + amount
                : key.formatAmount(amount, AmountFormat.FULL);
        return Component.literal("• ").append(key.getDisplayName())
                .append(" " + amountText).withStyle(ChatFormatting.GRAY);
    }

    private static int clampInt(long amount) {
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, amount));
    }

    public static Component lightningText(LargeFactoryDisplayRecipe recipe) {
        long hv = recipe.highVoltage();
        long ehv = recipe.extremeHighVoltage();
        if (hv > 0 && ehv > 0) {
            return Component.translatable("jei.ae2lt.large_overload_factory.lightning_mixed", hv, ehv);
        }
        if (ehv > 0) {
            return Component.translatable("jei.ae2lt.overload_processing.lightning",
                    ehv, tierName(LightningKey.Tier.EXTREME_HIGH_VOLTAGE));
        }
        return Component.translatable("jei.ae2lt.overload_processing.lightning",
                hv, tierName(LightningKey.Tier.HIGH_VOLTAGE));
    }

    private static Component tierName(LightningKey.Tier tier) {
        return Component.translatable(tier == LightningKey.Tier.EXTREME_HIGH_VOLTAGE
                ? "ae2lt.gui.lightning_simulation.tier.extreme_high_voltage"
                : "ae2lt.gui.lightning_simulation.tier.high_voltage");
    }

    private static String compactEnergy(long energy) {
        if (energy >= 1_000_000_000L) return compactValue(energy / 1_000_000_000D, "G");
        if (energy >= 1_000_000L) return compactValue(energy / 1_000_000D, "M");
        if (energy >= 1_000L) return compactValue(energy / 1_000D, "k");
        return Long.toString(energy);
    }

    private static String compactValue(double value, String suffix) {
        double rounded = Math.round(value * 10.0D) / 10.0D;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.0001D) {
            return Long.toString(Math.round(rounded)) + suffix;
        }
        return rounded + suffix;
    }
}
