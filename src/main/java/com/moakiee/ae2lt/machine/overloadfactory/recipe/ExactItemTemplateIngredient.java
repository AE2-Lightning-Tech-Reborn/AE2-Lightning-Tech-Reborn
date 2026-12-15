package com.moakiee.ae2lt.machine.overloadfactory.recipe;

import java.util.Objects;
import java.util.stream.Stream;

import com.mojang.serialization.MapCodec;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;
import org.jetbrains.annotations.Nullable;

/** Resolves default components when matching, after the recipe prepare stage. */
public final class ExactItemTemplateIngredient implements ICustomIngredient {
    public static final MapCodec<ExactItemTemplateIngredient> CODEC = ItemStackTemplate.CODEC.fieldOf("stack")
            .xmap(ExactItemTemplateIngredient::new, ExactItemTemplateIngredient::template);

    private final ItemStackTemplate template;
    private @Nullable ItemStack resolved;

    public ExactItemTemplateIngredient(ItemStackTemplate template) {
        this.template = Objects.requireNonNull(template).withCount(1);
    }

    public static Ingredient of(ItemStackTemplate template) {
        return new ExactItemTemplateIngredient(template).toVanilla();
    }

    public ItemStackTemplate template() { return template; }

    @Override
    public boolean test(ItemStack stack) {
        if (!stack.is(template.item())) return false;
        if (resolved == null) resolved = template.create();
        return ItemStack.isSameItemSameComponents(stack, resolved);
    }

    @Override public Stream<Holder<Item>> items() { return Stream.of(template.item()); }
    @Override public boolean isSimple() { return false; }
    @Override public IngredientType<?> getType() { return ModRecipeTypes.EXACT_ITEM_TEMPLATE_INGREDIENT.get(); }
    @Override public SlotDisplay display() { return new SlotDisplay.ItemStackSlotDisplay(template); }

    @Override
    public boolean equals(Object other) {
        return other instanceof ExactItemTemplateIngredient ingredient && template.equals(ingredient.template);
    }

    @Override public int hashCode() { return template.hashCode(); }
}
