package com.moakiee.ae2lt.blockentity;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.structure.Structure;
import com.moakiee.ae2lt.util.LegacyTransferBridge.MutableItemSlots;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.block.FirmamentConversionCoreBlock;
import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import com.moakiee.ae2lt.machine.firmament.FirmamentConversionAutomationInventory;
import com.moakiee.ae2lt.machine.firmament.FirmamentConversionInventory;
import com.moakiee.ae2lt.machine.firmament.recipe.FirmamentConversionLockedRecipe;
import com.moakiee.ae2lt.machine.firmament.recipe.FirmamentConversionRecipeCandidate;
import com.moakiee.ae2lt.machine.firmament.recipe.FirmamentConversionRecipeService;
import com.moakiee.ae2lt.registry.ModBlockEntities;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.util.NativeStackDropHelper;

public class FirmamentConversionCoreBlockEntity extends BlockEntity {
    public static final int MAX_BATCH_SIZE = 16;
    private static final Identifier FIRMAMENT_STARSHIP_ID =
            Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "firmament_starship");
    private static final String TAG_INVENTORY = "Inventory";
    private static final String TAG_LOCKED_RECIPE = "LockedRecipe";
    private static final String TAG_PROGRESS = "Progress";
    private static final String TAG_INITIAL_LOOT_ROLLED = "InitialLootRolled";

    private final FirmamentConversionInventory inventory =
            new FirmamentConversionInventory(this::onInventoryChanged, this::isAdvanced);
    private final FirmamentConversionAutomationInventory automationInventory =
            new FirmamentConversionAutomationInventory(inventory, () -> !isOwnedByLargeFactory());
    private FirmamentConversionLockedRecipe lockedRecipe;
    private int progress;
    private boolean initialLootRolled;
    // Structure membership is fixed for a placed block; cache after first lookup.
    private Boolean insideStarship;

    public FirmamentConversionCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FIRMAMENT_CONVERSION_CORE.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, FirmamentConversionCoreBlockEntity be) {
        if (!level.isClientSide()) {
            be.tickServer();
        }
    }

    public FirmamentConversionInventory getInventory() {
        return inventory;
    }

    public boolean isAdvanced() {
        return getBlockState().getValue(FirmamentConversionCoreBlock.ADVANCED);
    }

    public int getBatchSize() {
        return isAdvanced() ? MAX_BATCH_SIZE : 1;
    }

    public boolean tryUpgrade(Player player, InteractionHand hand) {
        if (isOwnedByLargeFactory()) {
            return false;
        }
        ItemStack held = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel) || isAdvanced() || !player.isShiftKeyDown()
                || !player.getAbilities().mayBuild || player.isSpectator()
                || !held.is(ModItems.LIGHTNING_COLLAPSE_MATRIX.get())
                || !player.mayUseItemAt(worldPosition, Direction.UP, held)
                || !PlayerWorldActions.mayInteract(player, level, worldPosition,
                        hand, Direction.UP, Vec3.atCenterOf(worldPosition))) {
            return false;
        }
        if (!level.setBlock(worldPosition,
                getBlockState().setValue(FirmamentConversionCoreBlock.ADVANCED, true),
                Block.UPDATE_ALL)) {
            return false;
        }
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        setChanged();
        return true;
    }

    public MutableItemSlots getAutomationInventory() {
        return automationInventory;
    }

    public int getProgress() {
        return progress;
    }

    public int getProcessTime() {
        return lockedRecipe != null ? lockedRecipe.processTime() : 0;
    }

    public boolean isInsideFirmamentStarship() {
        return canProcessHere();
    }

    public boolean isOwnedByLargeFactory() {
        return level != null && com.moakiee.ae2lt.machine.largeoverload.LargeFactoryWorld.firmamentOwned(level, worldPosition);
    }

    public boolean canJoinLargeFactory() {
        if (lockedRecipe != null || progress != 0) {
            return false;
        }
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (!inventory.getStackInSlot(slot).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public boolean hasInactiveSpiritCoreOutput() {
        for (int slot = FirmamentConversionInventory.SLOT_OUTPUT_0;
             slot <= FirmamentConversionInventory.SLOT_OUTPUT_3;
             slot++) {
            if (inventory.getStackInSlot(slot).is(ModItems.INACTIVE_FIRMAMENT_SPIRIT_CORE.get())) {
                return true;
            }
        }
        return false;
    }

    public boolean insertHeldItem(Player player, InteractionHand hand) {
        if (isOwnedByLargeFactory()) {
            return false;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty()) {
            return false;
        }

        ItemStack attempted = held.copy();
        ItemStack remainder = automationInventory.insertItem(attempted, false);
        int inserted = held.getCount() - remainder.getCount();
        if (inserted <= 0) {
            return false;
        }

        if (!player.getAbilities().instabuild) {
            held.shrink(inserted);
        }
        setChanged();
        return true;
    }

    public boolean extractToPlayer(Player player) {
        if (isOwnedByLargeFactory()) {
            return false;
        }
        ItemStack extracted = ItemStack.EMPTY;
        for (int slot = FirmamentConversionInventory.SLOT_OUTPUT_0;
             slot <= FirmamentConversionInventory.SLOT_OUTPUT_3;
             slot++) {
            extracted = inventory.extractItem(slot, FirmamentConversionInventory.SLOT_LIMIT, false);
            if (!extracted.isEmpty()) {
                break;
            }
        }
        if (extracted.isEmpty()) {
            for (int slot = FirmamentConversionInventory.SLOT_INPUT_0;
                 slot <= FirmamentConversionInventory.SLOT_INPUT_2;
                 slot++) {
                extracted = inventory.extractItem(slot, FirmamentConversionInventory.SLOT_LIMIT, false);
                if (!extracted.isEmpty()) {
                    break;
                }
            }
        }
        if (extracted.isEmpty()) {
            return false;
        }

        ItemStack remainder = extracted.copy();
        player.addItem(remainder);
        if (!remainder.isEmpty() && level != null) {
            NativeStackDropHelper.popResource(level, worldPosition, remainder);
        }
        setChanged();
        return true;
    }

    public void addDrops(List<ItemStack> drops) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                NativeStackDropHelper.addDrops(drops, stack);
            }
        }
    }

    public void dropContents(Level level, BlockPos pos) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                NativeStackDropHelper.popResource(level, pos, stack);
            }
        }
        inventory.clear();
    }

    private void tickServer() {
        if (isOwnedByLargeFactory()) {
            return;
        }
        if (!canProcessHere()) {
            if (lockedRecipe != null || progress != 0) {
                abortProcessing();
            }
            return;
        }

        if (lockedRecipe == null) {
            lockCurrentRecipe();
            return;
        }

        Optional<FirmamentConversionRecipeCandidate> candidate =
                FirmamentConversionRecipeService.findLockedRecipeMatch(level, inventory, lockedRecipe);
        if (candidate.isEmpty()) {
            abortProcessing();
            return;
        }

        progress++;
        if (progress >= lockedRecipe.processTime()) {
            // Complete whole recipe copies, rechecking materials and output room after each one.
            // Keep the same locked recipe throughout this batch, even after completion clears the field.
            var completingRecipe = lockedRecipe;
            int batchSize = getBatchSize();
            for (int batch = 0; batch < batchSize; batch++) {
                if (!completeLockedRecipe(completingRecipe, candidate.get())) {
                    abortProcessing();
                    break;
                }
                if (batch + 1 == batchSize) {
                    break;
                }
                candidate = FirmamentConversionRecipeService.findLockedRecipeMatch(
                        level, inventory, completingRecipe);
                if (candidate.isEmpty()) {
                    break;
                }
            }
        } else {
            setChanged();
        }
    }

    public void initializeNaturalLoot(RandomSource random) {
        if (initialLootRolled) {
            return;
        }

        initialLootRolled = true;
        if (random.nextBoolean()) {
            inventory.insertRecipeOutput(
                    new ItemStack(ModItems.INACTIVE_FIRMAMENT_SPIRIT_CORE.get()), false);
        }
        setChanged();
    }

    private Optional<FirmamentConversionLockedRecipe> lockCurrentRecipe() {
        Optional<FirmamentConversionRecipeCandidate> candidate =
                FirmamentConversionRecipeService.findFirstProcessable(level, inventory);
        if (candidate.isEmpty()) {
            return Optional.empty();
        }

        lockedRecipe = FirmamentConversionLockedRecipe.fromCandidate(candidate.get());
        progress = 0;
        setChanged();
        return Optional.of(lockedRecipe);
    }

    private boolean canProcessHere() {
        if (insideStarship != null) {
            return insideStarship;
        }
        insideStarship = computeInsideStarship();
        return insideStarship;
    }

    private boolean computeInsideStarship() {
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }

        Structure structure = serverLevel.registryAccess()
                .lookupOrThrow(Registries.STRUCTURE)
                .getValue(FIRMAMENT_STARSHIP_ID);
        if (structure == null) {
            return false;
        }

        return serverLevel.structureManager()
                .getStructureWithPieceAt(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), structure)
                .isValid();
    }

    public boolean completeLockedRecipe(
            FirmamentConversionLockedRecipe lockedRecipe,
            FirmamentConversionRecipeCandidate candidate) {
        List<ItemStack> results = lockedRecipe.results();
        if (!inventory.canAcceptRecipeOutputs(results)) {
            return false;
        }

        ItemStack[] extractedInputs = new ItemStack[FirmamentConversionInventory.SLOT_INPUT_2 + 1];
        for (int slot = FirmamentConversionInventory.SLOT_INPUT_0;
             slot <= FirmamentConversionInventory.SLOT_INPUT_2;
             slot++) {
            int toConsume = candidate.match().getConsumptionForSlot(slot);
            if (toConsume <= 0) {
                continue;
            }
            ItemStack extracted = inventory.extractItem(slot, toConsume, false);
            if (extracted.getCount() != toConsume) {
                rollbackInputs(extractedInputs);
                if (!extracted.isEmpty()) {
                    inventory.insertItem(slot, extracted, false);
                }
                return false;
            }
            extractedInputs[slot] = extracted;
        }

        if (!inventory.insertRecipeOutputs(results)) {
            rollbackInputs(extractedInputs);
            return false;
        }

        clearLockedRecipe();
        progress = 0;
        setChanged();
        return true;
    }

    private void rollbackInputs(ItemStack[] extractedInputs) {
        for (int slot = FirmamentConversionInventory.SLOT_INPUT_0;
             slot <= FirmamentConversionInventory.SLOT_INPUT_2;
             slot++) {
            ItemStack extracted = extractedInputs[slot];
            if (extracted != null && !extracted.isEmpty()) {
                inventory.insertItem(slot, extracted, false);
            }
        }
    }

    private void abortProcessing() {
        clearLockedRecipe();
        progress = 0;
        setChanged();
    }

    private void clearLockedRecipe() {
        lockedRecipe = null;
    }

    private void onInventoryChanged() {
        setChanged();
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.writableTag(output);
        HolderLookup.Provider registries = this.level != null ? this.level.registryAccess() : net.minecraft.core.RegistryAccess.EMPTY;
        super.saveAdditional(output);
        inventory.saveToTag(tag, TAG_INVENTORY, registries);
        tag.putInt(TAG_PROGRESS, progress);
        tag.putBoolean(TAG_INITIAL_LOOT_ROLLED, initialLootRolled);
        if (lockedRecipe != null) {
            tag.put(TAG_LOCKED_RECIPE, lockedRecipe.toTag(registries));
        } else {
            tag.remove(TAG_LOCKED_RECIPE);
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        HolderLookup.Provider registries = input.lookup();
        super.loadAdditional(input);
        inventory.loadFromTag(tag, TAG_INVENTORY, registries);
        progress = Math.max(0, tag.getIntOr(TAG_PROGRESS, 0));
        initialLootRolled = tag.getBooleanOr(TAG_INITIAL_LOOT_ROLLED, false);
        if (com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_LOCKED_RECIPE, Tag.TAG_COMPOUND)) {
            lockedRecipe = FirmamentConversionLockedRecipe.fromTag(tag.getCompoundOrEmpty(TAG_LOCKED_RECIPE), registries);
        } else {
            lockedRecipe = null;
        }
        if (lockedRecipe == null) {
            progress = 0;
        } else {
            progress = Math.min(progress, lockedRecipe.processTime());
        }
    }

    public void clearContent() {
        inventory.clear();
        clearLockedRecipe();
        progress = 0;
    }
    @Override
    public void preRemoveSideEffects(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState oldState) {
        if (this.level != null) dropContents(this.level, pos);
        super.preRemoveSideEffects(pos, oldState);
    }

}
