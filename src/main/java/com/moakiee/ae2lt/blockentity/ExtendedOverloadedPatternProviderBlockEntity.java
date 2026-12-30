package com.moakiee.ae2lt.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import appeng.api.stacks.AEItemKey;

import com.moakiee.ae2lt.api.pattern.PatternProviderUiProfile;
import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic;
import com.moakiee.ae2lt.registry.ModBlockEntities;
import com.moakiee.ae2lt.registry.ModBlocks;

public class ExtendedOverloadedPatternProviderBlockEntity extends OverloadedPatternProviderBlockEntity
        implements PatternProviderUiProfile {
    public static final String TITLE_TRANSLATION_KEY = "ae2lt.gui.title.extended_overloaded_pattern_provider";

    public ExtendedOverloadedPatternProviderBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.EXTENDED_OVERLOADED_PATTERN_PROVIDER.get(), pos, blockState);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  ExtendedOverloadedPatternProviderBlockEntity be) {
        OverloadedPatternProviderBlockEntity.serverTick(level, pos, state, be);
    }

    @Override
    public int getTotalPatternCapacity() {
        // AE2 calls createLogic() in its constructor, before assigning the logic field.
        if (logic != null) {
            return logic.getPatternInv().size();
        }
        return ExtendedPatternProviderCapacity.slotsForPages(AE2LTCommonConfig.extendedPatternProviderPages());
    }

    @Override
    protected void writeToStream(RegistryFriendlyByteBuf data) {
        super.writeToStream(data);
        data.writeByte(getTotalPatternCapacity() / SLOTS_PER_PAGE);
    }

    @Override
    protected boolean readFromStream(RegistryFriendlyByteBuf data) {
        boolean changed = super.readFromStream(data);
        // AE2 builds every pattern slot before it reads menu initial data or @GuiSync.
        // The block update also supplies the snapshot used by remote device menus.
        if (data.isReadable() && logic instanceof OverloadedPatternProviderLogic provider) {
            changed |= provider.syncClientPatternPages(data.readUnsignedByte());
        }
        return changed;
    }

    @Override
    public String ae2lt$titleTranslationKey() {
        return TITLE_TRANSLATION_KEY;
    }

    @Override
    public ItemStack getMainMenuIcon() {
        return new ItemStack(ModBlocks.EXTENDED_OVERLOADED_PATTERN_PROVIDER.get());
    }

    @Override
    public AEItemKey getTerminalIcon() {
        return AEItemKey.of(ModBlocks.EXTENDED_OVERLOADED_PATTERN_PROVIDER.get());
    }

    @Override
    protected Item getItemFromBlockEntity() {
        return ModBlocks.EXTENDED_OVERLOADED_PATTERN_PROVIDER.get().asItem();
    }
}
