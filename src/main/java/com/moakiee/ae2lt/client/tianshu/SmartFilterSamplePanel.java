package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

public abstract class SmartFilterSamplePanel extends TerminalPanel {
    protected AEKey sample;

    protected SmartFilterSamplePanel(AbstractContainerMenu owner, String title, int width, int height) {
        super(owner, title, width, height);
    }

    @Override protected int panelLeft() {
        int center = super.panelLeft();
        return ModList.get().isLoaded("jei") ? Math.min(center, Math.max(2, width - panelWidth - 82)) : center;
    }

    public Rect2i bounds() { return new Rect2i(x, y, panelWidth, panelHeight); }
    public abstract Rect2i target();

    protected static AEKey sampleKey(ItemStack stack) {
        var generic = GenericStack.unwrapItemStack(stack);
        return stack.isEmpty() ? null : generic == null ? AEItemKey.of(stack) : generic.what();
    }

    public boolean acceptsMark(ItemStack stack) { return !stack.isEmpty(); }

    public final void mark(ItemStack stack) {
        if (stack.isEmpty() || acceptsMark(stack)) setSample(sampleKey(stack));
    }

    protected void setSample(AEKey key) { sample = key; }
}
