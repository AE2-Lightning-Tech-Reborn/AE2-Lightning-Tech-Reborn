package com.moakiee.ae2lt.debug;

import java.util.*;
import java.util.function.Consumer;
import appeng.api.config.*;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.*;
import appeng.api.storage.cells.*;
import appeng.core.definitions.*;
import appeng.menu.SlotSemantics;
import appeng.util.SettingsFrom;
import com.moakiee.ae2lt.blockentity.OverloadedIOPortBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem;
import com.moakiee.ae2lt.logic.transfer.OverloadedIOTransfer;
import com.moakiee.ae2lt.machine.lightningassembly.LightningAssemblyChamberInventory;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipe;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipeInput;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.menu.Ae2ltSlotSemantics;
import com.moakiee.ae2lt.menu.OverloadedIOPortMenu;
import com.mojang.authlib.GameProfile;
import com.moakiee.ae2lt.registry.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class OverloadedIOPortGameTests {
    private static final BlockPos POS = new BlockPos(2,2,2);
    private static final Map<Integer, Store> CELLS = new HashMap<>();
    private static boolean handlerRegistered;
    private static final AEKey STONE = AEItemKey.of(Items.STONE);
    private static final IActionSource SOURCE = IActionSource.empty();
    private static final long BASE_CAP = 8_388_608L;
    private static final IEnergySource UNLIMITED_POWER = (amount, mode, multiplier) -> amount;

    private static final class TestEnergy implements IEnergySource {
        double stored;
        int payments;
        TestEnergy(double stored) { this.stored = stored; }
        @Override public double extractAEPower(double amount, Actionable mode, PowerMultiplier multiplier) {
            double extracted = Math.min(stored, multiplier.multiply(amount));
            if (mode == Actionable.MODULATE) { stored -= extracted; payments++; }
            return multiplier.divide(extracted);
        }
    }

    static final class Store implements StorageCell {
        final Map<AEKey,Long> amounts = new LinkedHashMap<>();
        long capacity = Long.MAX_VALUE;
        boolean insert = true, extract = true, rejectActual, rejectRefund;
        AEKey only;
        int probes, extractCalls, insertCalls, enumerations, persists;
        @Override public long insert(AEKey key,long n,Actionable mode,IActionSource source) {
            insertCalls++;
            if (mode == Actionable.SIMULATE) probes++;
            if (!insert || (only != null && !only.equals(key)) || (mode==Actionable.MODULATE && rejectActual)) return 0;
            long accepted=Math.min(n,capacity-amounts.getOrDefault(key,0L));
            if (mode==Actionable.MODULATE && accepted>0) amounts.merge(key,accepted,Math::addExact);
            return accepted;
        }
        @Override public long extract(AEKey key,long n,Actionable mode,IActionSource source) {
            extractCalls++;
            if (!extract) return 0;
            long taken=Math.min(n,amounts.getOrDefault(key,0L));
            if (mode==Actionable.MODULATE && taken>0) {
                amounts.compute(key,(k,v)->v==taken?null:v-taken);
                if(rejectRefund) insert=false;
            }
            return taken;
        }
        @Override public void getAvailableStacks(KeyCounter counter) {
            enumerations++; amounts.forEach(counter::add);
        }
        @Override public Component getDescription() { return Component.literal("IO test storage"); }
        @Override public CellState getStatus() { return amounts.isEmpty()?CellState.EMPTY:amounts.values().stream().anyMatch(n->n>=capacity)?CellState.FULL:CellState.NOT_EMPTY; }
        @Override public double getIdleDrain() { return 0; }
        @Override public void persist() { persists++; }
    }
    private static ItemStack cell(Store store) {
        if (!handlerRegistered) {
            StorageCells.addCellHandler(new ICellHandler() {
                @Override public boolean isCell(ItemStack stack) {
                    return stack.is(Items.PAPER) && stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).contains("ioTestCell");
                }
                @Override public StorageCell getCellInventory(ItemStack stack,ISaveProvider save) {
                    return isCell(stack) ? CELLS.get(stack.get(DataComponents.CUSTOM_DATA).copyTag().getInt("ioTestCell")) : null;
                }
            }); handlerRegistered=true;
        }
        int id=CELLS.size()+1;CELLS.put(id,store);
        var stack=new ItemStack(Items.PAPER);var tag=new CompoundTag();tag.putInt("ioTestCell",id);
        stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));return stack;
    }
    private static void fixture(GameTestHelper h,Consumer<OverloadedIOPortBlockEntity> run) {
        h.setBlock(POS,ModBlocks.OVERLOADED_IO_PORT.get());
        h.setBlock(POS.below(),AEBlocks.CREATIVE_ENERGY_CELL.block());
        OverloadedIOPortBlockEntity be=h.getBlockEntity(POS);
        h.startSequence().thenWaitUntil(()->h.assertTrue(be.getMainNode().isActive(),"powered and channelled AE2 node"))
                .thenExecute(()->run.accept(be));
    }
    private static void mount(OverloadedIOPortBlockEntity be,MEStorage store) {
        be.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m->m.mount(store,0));
    }
    private static void tick(OverloadedIOPortBlockEntity be) { be.tickingRequest(be.getMainNode().getNode(),1); }
    private static void setMode(OverloadedIOPortBlockEntity be,OperationMode mode,FullnessMode fullness) {
        be.getConfigManager().putSetting(Settings.OPERATION_MODE,mode);
        be.getConfigManager().putSetting(Settings.FULLNESS_MODE,fullness);
    }
    private static long stored(OverloadedIOPortBlockEntity be,AEKey key) {
        return be.getMainNode().getGrid().getStorageService().getInventory().extract(key,Long.MAX_VALUE,Actionable.SIMULATE,SOURCE);
    }
    private static ItemStack filter(boolean inverted, boolean fuzzy, AEKey... keys) {
        var stack = new ItemStack(ModItems.OVERLOADED_FILTER_COMPONENT.get());
        var item = (OverloadedFilterComponentItem) stack.getItem();
        var config = item.getConfigInventory(stack);
        for (int i=0; i<keys.length; i++) config.setStack(i, new GenericStack(keys[i], 1));
        if (inverted) item.getUpgrades(stack).setItemDirect(0, AEItems.INVERTER_CARD.stack());
        if (fuzzy) item.getUpgrades(stack).setItemDirect(1, AEItems.FUZZY_CARD.stack());
        return stack;
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filterEmptyEjectsRealCellAfterAllowedContentsAreDrained(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);
            var dirt=AEItemKey.of(Items.DIRT);var stack=AEItems.ITEM_CELL_256K.stack();
            var from=StorageCells.getCellInventory(stack,null);
            h.assertTrue(from.insert(dirt,128,Actionable.MODULATE,SOURCE)==128
                    && from.insert(STONE,1000,Actionable.MODULATE,SOURCE)==1000,"seed real filtered cell");
            from.persist();
            be.getFilterInventory().setItemDirect(0,filter(false,false,STONE));
            be.getInternalInventory().setItemDirect(0,stack);tick(be);
            h.assertTrue(target.amounts.getOrDefault(STONE,0L)==1000 && !target.amounts.containsKey(dirt),"only whitelisted type empties");
            h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty(),"filtered EMPTY ejects once allowed contents are drained");
            var output=StorageCells.getCellInventory(be.getInternalInventory().getStackInSlot(6),null);
            h.assertTrue(output!=null && output.getStatus()!=CellState.EMPTY
                    && output.getAvailableStacks().get(dirt)==128 && output.getAvailableStacks().get(STONE)==0,
                    "output cell persists excluded contents without retaining allowed contents");h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filterEmptyBlacklistLeavesExcludedContentsInOutputCell(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();
            var dirt=AEItemKey.of(Items.DIRT);from.amounts.put(dirt,128L);from.amounts.put(STONE,1000L);
            var stack=cell(from);be.getFilterInventory().setItemDirect(0,filter(true,false,dirt));
            be.getInternalInventory().setItemDirect(0,stack);tick(be);
            h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty()
                    && ItemStack.isSameItemSameComponents(stack,be.getInternalInventory().getStackInSlot(6)),"blacklist also defines filtered EMPTY");
            h.assertTrue(from.amounts.size()==1 && from.amounts.get(dirt)==128
                    && target.amounts.getOrDefault(STONE,0L)==1000 && !target.amounts.containsKey(dirt),"blacklisted contents remain owned by the output cell");h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filterEmptyWithNoMatchingContentsEjectsWithoutTransfer(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();
            var dirt=AEItemKey.of(Items.DIRT);from.amounts.put(dirt,128L);var stack=cell(from);
            be.getFilterInventory().setItemDirect(0,filter(false,false,STONE));
            be.getInternalInventory().setItemDirect(0,stack);tick(be);
            h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty()
                    && ItemStack.isSameItemSameComponents(stack,be.getInternalInventory().getStackInSlot(6)),"no matching contents is already empty for the filter");
            h.assertTrue(from.extractCalls==0 && target.insertCalls==0 && be.getLastBatches()==0
                    && from.amounts.get(dirt)==128,"moving a filtered-empty cell does not move or charge a resource batch");h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filterEmptyWaitsForRejectedResourcesButHalfStillEjects(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();target.insert=false;mount(be,target);var from=new Store();
            var dirt=AEItemKey.of(Items.DIRT);from.amounts.put(dirt,128L);from.amounts.put(STONE,1000L);
            var stack=cell(from);be.getFilterInventory().setItemDirect(0,filter(false,false,STONE));
            be.getInternalInventory().setItemDirect(0,stack);tick(be);
            h.assertTrue(!be.getInternalInventory().getStackInSlot(0).isEmpty(),"destination rejection is not filtered EMPTY");
            h.runAfterDelay(5,()->{tick(be);
                h.assertTrue(!be.getInternalInventory().getStackInSlot(0).isEmpty()
                        && be.getInternalInventory().getStackInSlot(6).isEmpty(),"EMPTY waits while allowed contents remain blocked");
                setMode(be,OperationMode.EMPTY,FullnessMode.HALF);
            });
            h.runAfterDelay(10,()->{tick(be);
                h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty()
                        && ItemStack.isSameItemSameComponents(stack,be.getInternalInventory().getStackInSlot(6)),"HALF still ejects after a no-progress pass");
                h.assertTrue(from.amounts.get(STONE)==1000 && from.amounts.get(dirt)==128
                        && target.amounts.isEmpty(),"blocked HALF output retains both allowed and excluded resources");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void emptyFilterRulesStillRequireAnEntirelyEmptyCell(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();target.insert=false;mount(be,target);var from=new Store();from.amounts.put(STONE,1000L);
            be.getFilterInventory().setItemDirect(0,filter(false,false));
            be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            h.assertTrue(!be.getInternalInventory().getStackInSlot(0).isEmpty(),"empty whitelist is unrestricted, not an empty set of allowed resources");
            h.runAfterDelay(5,()->{
                be.getFilterInventory().setItemDirect(0,filter(true,false));tick(be);
                h.assertTrue(!be.getInternalInventory().getStackInSlot(0).isEmpty(),"empty blacklist also waits for remaining resources");
                target.insert=true;
            });
            h.runAfterDelay(10,()->{tick(be);
                h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty() && from.amounts.isEmpty()
                        && target.amounts.getOrDefault(STONE,0L)==1000,"unrestricted filter ejects after all contents are drained");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filteredEmptyChecksNewContentsAfterMultiTickScan(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();
            var dirt=AEItemKey.of(Items.DIRT);var diamond=AEItemKey.of(Items.DIAMOND);var iron=AEItemKey.of(Items.IRON_INGOT);
            from.amounts.put(STONE,100L);from.amounts.put(dirt,200L);from.amounts.put(iron,400L);
            var gold=AEItemKey.of(Items.GOLD_INGOT);var coal=AEItemKey.of(Items.COAL);var copper=AEItemKey.of(Items.COPPER_INGOT);
            from.amounts.put(gold,100L);from.amounts.put(coal,100L);from.amounts.put(copper,100L);
            be.getFilterInventory().setItemDirect(0,filter(false,false,STONE,dirt,gold,coal,copper,diamond));
            be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            from.amounts.put(diamond,300L);
            h.runAfterDelay(5,()->{tick(be);
                h.assertTrue(!be.getInternalInventory().getStackInSlot(0).isEmpty()
                        && from.amounts.getOrDefault(diamond,0L)==300,"new allowed contents prevent EMPTY even after the original scan completes");});
            h.runAfterDelay(10,()->{tick(be);
                h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty()
                        && target.amounts.getOrDefault(diamond,0L)==300 && from.amounts.size()==1
                        && from.amounts.get(iron)==400,"next pass transfers the new key before ejecting with excluded contents");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filteredEmptyInFillModeChecksTheCellNotTheNetwork(GameTestHelper h) {
        fixture(h,be->{
            var network=new Store();mount(be,network);var destination=new Store();var dirt=AEItemKey.of(Items.DIRT);
            destination.amounts.put(dirt,128L);destination.amounts.put(STONE,1000L);
            setMode(be,OperationMode.FILL,FullnessMode.EMPTY);
            be.getFilterInventory().setItemDirect(0,filter(false,false,STONE));
            be.getInternalInventory().setItemDirect(0,cell(destination));tick(be);
            h.assertTrue(!be.getInternalInventory().getStackInSlot(0).isEmpty(),"empty network does not make a cell with matching contents empty");
            destination.amounts.remove(STONE);
            h.runAfterDelay(5,()->{tick(be);
                h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty()
                        && !be.getInternalInventory().getStackInSlot(6).isEmpty()
                        && destination.amounts.get(dirt)==128,"FILL uses the same filtered cell-empty condition");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filterFillBlacklistSkipsUnwantedTypes(GameTestHelper h) {
        fixture(h,be->{
            var network=new Store();var dirt=AEItemKey.of(Items.DIRT);
            network.amounts.put(STONE,1000L);network.amounts.put(dirt,2000L);mount(be,network);
            var destination=new Store();setMode(be,OperationMode.FILL,FullnessMode.FULL);
            be.getFilterInventory().setItemDirect(0,filter(true,false,STONE));
            be.getInternalInventory().setItemDirect(0,cell(destination));tick(be);
            h.assertTrue(destination.amounts.getOrDefault(dirt,0L)==2000 && !destination.amounts.containsKey(STONE),"blacklist applies to network-to-cell transfers immediately");
            h.assertTrue(network.amounts.get(STONE)==1000 && destination.probes==3 && be.getLastBatches()==1,
                    "only the permitted key is probed for storage and power and spends a batch");
            h.assertTrue(!be.getInternalInventory().getStackInSlot(0).isEmpty(),"filtered completion does not mean physically full");h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filterReplacementInvalidatesScanWithoutResettingCooldown(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();
            // Keep the cell queued so this test can replace rules after a filtered drain completes.
            setMode(be,OperationMode.EMPTY,FullnessMode.FULL);
            var dirt=AEItemKey.of(Items.DIRT);var diamond=AEItemKey.of(Items.DIAMOND);
            from.amounts.put(STONE,2*BASE_CAP);from.amounts.put(dirt,200L);from.amounts.put(diamond,300L);
            be.getFilterInventory().setItemDirect(0,filter(false,false,STONE,dirt));
            be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            h.assertTrue(target.amounts.size()==2 && !target.amounts.containsKey(diamond),"initial whitelist applies");
            be.getFilterInventory().setItemDirect(0,filter(false,false,diamond));tick(be);
            h.assertTrue(target.amounts.size()==2,"filter swap cannot reset cooldown");
            h.runAfterDelay(5,()->{tick(be);
                h.assertTrue(target.amounts.getOrDefault(diamond,0L)==300 && from.amounts.size()==1,"old scan invalidated and cached rejection replaced");
                be.getFilterInventory().setItemDirect(0,ItemStack.EMPTY);
            });
            h.runAfterDelay(10,()->{tick(be);h.assertTrue(from.amounts.isEmpty() && target.amounts.size()==3,"removing filter allows remaining resource");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filterSupportsFluidLightningAndExactComponents(GameTestHelper h) {
        var water=AEFluidKey.of(Fluids.WATER);
        var mixed=filter(false,false,water,LightningKey.HIGH_VOLTAGE);
        var item=(OverloadedFilterComponentItem)mixed.getItem();var matcher=item.createMatcher(mixed);
        h.assertTrue(matcher.test(water) && matcher.test(LightningKey.HIGH_VOLTAGE) && !matcher.test(STONE),"all registered key types share filter semantics");
        var pristine=new ItemStack(Items.DIAMOND_PICKAXE);var damaged=pristine.copy();damaged.setDamageValue(25);
        var exact=filter(false,false,AEItemKey.of(pristine));
        h.assertTrue(!item.createMatcher(exact).test(AEItemKey.of(damaged)),"precise comparison retains damage components");
        item.getUpgrades(exact).setItemDirect(0,AEItems.FUZZY_CARD.stack());
        h.assertTrue(item.createMatcher(exact).test(AEItemKey.of(damaged)),"fuzzy card permits damage variation");
        h.assertTrue(item.createMatcher(filter(true,false)).test(STONE),"empty inverted filter remains unrestricted");
        fixture(h,be->{
            var from=new Store();var target=new Store();mount(be,target);
            from.amounts.put(STONE,50L);from.amounts.put(water,10_000L);from.amounts.put(LightningKey.HIGH_VOLTAGE,200L);
            be.getFilterInventory().setItemDirect(0,mixed);be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            h.runAfterDelay(5,()->{tick(be);
                h.assertTrue(target.amounts.getOrDefault(water,0L)==10_000 && target.amounts.getOrDefault(LightningKey.HIGH_VOLTAGE,0L)==200 && !target.amounts.containsKey(STONE),"fluid and lightning move, excluded items remain");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filterInventoryPersistsAndDropsExactlyOnce(GameTestHelper h) {
        fixture(h,be->{
            var configured=filter(true,true,STONE);
            h.assertTrue(!be.getFilterInventory().insertItem(0,new ItemStack(Items.DIRT),false).isEmpty(),"filter slot rejects unrelated items");
            var two=configured.copyWithCount(2);
            h.assertTrue(be.getFilterInventory().insertItem(0,two,false).getCount()==1,"filter slot accepts exactly one component");
            var saved=be.saveWithFullMetadata(h.getLevel().registryAccess());
            var restored=new OverloadedIOPortBlockEntity(be.getBlockPos(),be.getBlockState());restored.setLevel(h.getLevel());restored.loadTag(saved,h.getLevel().registryAccess());
            h.assertTrue(ItemStack.isSameItemSameComponents(restored.getFilterInventory().getStackInSlot(0),configured),"rules and upgrade cards survive save/load");
            var copied=new OverloadedIOPortBlockEntity(be.getBlockPos(),be.getBlockState());copied.setLevel(h.getLevel());
            copied.importSettings(SettingsFrom.MEMORY_CARD,be.exportSettings(SettingsFrom.MEMORY_CARD,null),null);
            h.assertTrue(copied.getFilterInventory().isEmpty(),"memory card cannot duplicate the component");
            saved.remove("filterInventory");copied.loadTag(saved,h.getLevel().registryAccess());
            h.assertTrue(copied.getFilterInventory().isEmpty(),"old saves without a filter remain compatible");
            // AE2 spawns inventory drops from onRemove, separately from the block loot table.
            h.getLevel().destroyBlock(be.getBlockPos(),true);
            var drops=h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(be.getBlockPos()).inflate(1));
            h.assertTrue(drops.stream().map(net.minecraft.world.entity.item.ItemEntity::getItem)
                    .filter(s->ItemStack.isSameItemSameComponents(s,configured)).mapToInt(ItemStack::getCount).sum()==1,"ordinary break drops one configured filter");
            be.clearContent();h.assertTrue(be.getFilterInventory().isEmpty(),"clearing block removes filter");h.succeed();
        });
    }

    /** Counts structural work without relying on AEItemKey interning or a GC timing assumption. */
    private static final class CountingKey extends AEKey {
        final int value;
        final AEKeyType type;
        int structuralCalls;
        CountingKey(int value) { this(value,AEKeyType.items()); }
        CountingKey(int value,AEKeyType type) { this.value=value;this.type=type; }
        @Override public int hashCode() { structuralCalls++;return value; }
        @Override public boolean equals(Object other) { structuralCalls++;return other instanceof CountingKey k && value==k.value; }
        @Override public AEKeyType getType() { return type; }
        @Override public AEKey dropSecondary() { return this; }
        @Override public CompoundTag toTag(HolderLookup.Provider registries) { throw new UnsupportedOperationException(); }
        @Override public Object getPrimaryKey() { structuralCalls++;return Items.STONE; }
        @Override public ResourceLocation getId() { return ResourceLocation.parse("ae2lt:test_key"); }
        @Override public void writeToPacket(net.minecraft.network.RegistryFriendlyByteBuf out) { throw new UnsupportedOperationException(); }
        @Override protected Component computeDisplayName() { return Component.literal("test key"); }
        @Override public void addDrops(long amount,List<ItemStack> drops,net.minecraft.world.level.Level level,BlockPos pos) { throw new UnsupportedOperationException(); }
        @Override public boolean hasComponents() { return false; }
    }
    @GameTest(template="lt_empty")
    public static void filterCacheUsesIdentityForBothOutcomes(GameTestHelper h) {
        var configured=new CountingKey(1);
        var matcher=OverloadedFilterComponentItem.createMatcher(Set.of(configured),null,false);
        for (int value : new int[]{1,2}) {
            var key=new CountingKey(value);boolean expected=value==1;
            h.assertTrue(matcher.test(key)==expected && key.structuralCalls>0,"first encounter computes precise rule");
            int coldCalls=key.structuralCalls;
            for(int i=0;i<1000;i++) h.assertTrue(matcher.test(key)==expected,"cached result stable");
            h.assertTrue(key.structuralCalls==coldCalls,"identity hits avoid all structural hashing/equality for true and false");
            var equalButDistinct=new CountingKey(value);
            h.assertTrue(matcher.test(equalButDistinct)==expected && equalButDistinct.structuralCalls>0,"equal distinct instances must miss identity cache");
            var inverted=OverloadedFilterComponentItem.createMatcher(Set.of(configured),null,true);
            h.assertTrue(inverted.test(key)!=expected,"new rule snapshot never reuses stale cached outcome");
        }
        var fuzzy=OverloadedFilterComponentItem.createMatcher(Set.of(configured),FuzzyMode.IGNORE_ALL,false);
        var variant=new CountingKey(3);h.assertTrue(fuzzy.test(variant),"fuzzy primary-key rule matches");
        int coldCalls=variant.structuralCalls;for(int i=0;i<1000;i++)fuzzy.test(variant);
        h.assertTrue(variant.structuralCalls==coldCalls,"fuzzy cache hit avoids repeated rule scans");h.succeed();
    }
    @GameTest(template="lt_empty")
    public static void interfaceFilterRebuildInvalidatesCachedDecisions(GameTestHelper h) {
        h.setBlock(POS,ModBlocks.OVERLOADED_INTERFACE.get());
        OverloadedInterfaceBlockEntity be=h.getBlockEntity(POS);var dirt=AEItemKey.of(Items.DIRT);
        be.getFilterInv().setItemDirect(0,filter(false,false,STONE));
        for(int i=0;i<10;i++)h.assertTrue(be.isInsertAllowedByFilter(STONE) && !be.isInsertAllowedByFilter(dirt),"interface uses same whitelist");
        be.getFilterInv().setItemDirect(0,filter(true,false,STONE));
        h.assertTrue(!be.isInsertAllowedByFilter(STONE) && be.isInsertAllowedByFilter(dirt),"interface cached true/false both invalidated on replacement");
        be.getFilterInv().setItemDirect(0,ItemStack.EMPTY);
        h.assertTrue(be.isInsertAllowedByFilter(STONE) && be.isInsertAllowedByFilter(dirt),"interface removal discards cached rejection");h.succeed();
    }

    @GameTest(template="lt_empty")
    public static void trillionItemsOneBatch(GameTestHelper h) {
        var from=new Store();var to=new Store();from.amounts.put(STONE,1_000_000_000_000L);
        var energy=new TestEnergy(1_000_000_000_000L);
        var result=OverloadedIOTransfer.move(from,to,STONE,SOURCE,energy);
        h.assertTrue(result.inserted()==1_000_000_000_000L && result.remainder()==0,"no item-count throttle");
        h.assertTrue(from.amounts.isEmpty()&&to.amounts.get(STONE)==result.inserted(),"exact conservation");
        h.assertTrue(from.extractCalls==2&&to.insertCalls==4&&energy.payments==1&&energy.stored==0,
                "constant storage calls and quantity-based power payment");h.succeed();
    }
    @GameTest(template="lt_empty")
    public static void nativeLongLimitDoesNotOverflow(GameTestHelper h) {
        var from=new Store();var to=new Store();from.amounts.put(STONE,Long.MAX_VALUE);
        var r=OverloadedIOTransfer.move(from,to,STONE,SOURCE,UNLIMITED_POWER);
        h.assertTrue(r.inserted()==Long.MAX_VALUE&&from.amounts.isEmpty()&&to.amounts.get(STONE)==Long.MAX_VALUE,"exact native long batch");h.succeed();
    }
    @GameTest(template="lt_empty")
    public static void partialCapacityAndRollback(GameTestHelper h) {
        var from=new Store();var to=new Store();from.amounts.put(STONE,1000L);to.capacity=37;
        var r=OverloadedIOTransfer.move(from,to,STONE,SOURCE,UNLIMITED_POWER);
        h.assertTrue(r.inserted()==37&&from.amounts.get(STONE)==963&&to.amounts.get(STONE)==37,"capacity bound before extraction");
        to.amounts.clear();to.rejectActual=true;r=OverloadedIOTransfer.move(from,to,STONE,SOURCE,UNLIMITED_POWER);
        h.assertTrue(r.inserted()==0&&r.remainder()==0&&from.amounts.get(STONE)==963,"sim/actual mismatch refunded");
        from.rejectRefund=true;r=OverloadedIOTransfer.move(from,to,STONE,SOURCE,UNLIMITED_POWER);
        h.assertTrue(r.remainder()==37&&from.amounts.get(STONE)==926,"unrefundable remainder remains owned");h.succeed();
    }
    @GameTest(template="lt_empty")
    public static void deniedExtractionAndInsufficientPowerDoNotMove(GameTestHelper h) {
        var from=new Store();var to=new Store();from.amounts.put(STONE,999L);from.extract=false;
        var r=OverloadedIOTransfer.move(from,to,STONE,SOURCE,(amount,mode,multiplier)->{throw new AssertionError("paid for denied extraction");});
        h.assertTrue(r.inserted()==0&&to.amounts.isEmpty(),"extraction permissions honored");
        from.extract=true;r=OverloadedIOTransfer.move(from,to,STONE,SOURCE,IEnergySource.empty());
        h.assertTrue(r.powerBlocked()&&from.extractCalls==2&&from.amounts.get(STONE)==999&&to.amounts.isEmpty(),
                "no power means no mutation");h.succeed();
    }
    @GameTest(template="lt_empty")
    public static void transferPowerMatchesAe2PoweredInsertAcrossResourceTypes(GameTestHelper h) {
        AEKey[] keys={STONE,AEFluidKey.of(Fluids.WATER),LightningKey.HIGH_VOLTAGE};
        for (var key:keys) {
            for (long amount:new long[]{1,125,1000,1_000_000_000_000L}) {
                for (double budget:new double[]{0,0.05,0.2,1,7.5,25,1000}) {
                    var expected=new Store();var referenceEnergy=new TestEnergy(budget);
                    long expectedAmount=StorageHelper.poweredInsert(referenceEnergy,expected,key,amount,SOURCE);
                    var from=new Store();from.amounts.put(key,amount);var to=new Store();var energy=new TestEnergy(budget);
                    var result=OverloadedIOTransfer.move(from,to,key,SOURCE,energy);
                    h.assertTrue(result.inserted()==expectedAmount && result.remainder()==0
                                    && to.amounts.getOrDefault(key,0L)==expectedAmount
                                    && from.amounts.getOrDefault(key,0L)==amount-expectedAmount
                                    && Math.abs(energy.stored-referenceEnergy.stored)<1e-6,
                            "AE2 power/rounding parity for "+key+", amount="+amount+", budget="+budget);
                }
            }
        }
        var from=new Store();var to=new Store();from.amounts.put(STONE,1000L);to.insert=false;
        var energy=new TestEnergy(1000);
        var result=OverloadedIOTransfer.move(from,to,STONE,SOURCE,energy);
        h.assertTrue(!result.powerBlocked()&&from.amounts.get(STONE)==1000&&energy.stored==1000
                &&energy.payments==0,"rejected storage does not consume power or report power loss");h.succeed();
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void actualItemCellAndDriveTransferAndPersist(GameTestHelper h) {
        h.setBlock(POS.west(),AEBlocks.DRIVE.block());
        var drive=(appeng.blockentity.storage.DriveBlockEntity)h.getBlockEntity(POS.west());
        drive.getInternalInventory().setItemDirect(0,AEItems.ITEM_CELL_256K.stack());
        fixture(h,be->{
            var stack=AEItems.ITEM_CELL_256K.stack();var cell=StorageCells.getCellInventory(stack,null);
            h.assertTrue(cell.insert(STONE,1_000_000,Actionable.MODULATE,SOURCE)==1_000_000,"seed real cell");cell.persist();
            be.getInternalInventory().setItemDirect(0,stack);tick(be);
            h.assertTrue(stored(be,STONE)==1_000_000,"million items sent to physical drive in one tick");
            h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty(),"empty disk moved to output");
            var output=be.getInternalInventory().getStackInSlot(6);
            h.assertTrue(StorageCells.getCellInventory(output,null).getStatus()==CellState.EMPTY,"output NBT persisted");
            h.assertTrue(be.getLastBatches()==1,"one resource batch");h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void fluidAndLightningUseSameBulkPath(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);
            var fluidStack=AEItems.FLUID_CELL_256K.stack();var fluid=StorageCells.getCellInventory(fluidStack,null);
            long water=fluid.insert(AEFluidKey.of(Fluids.WATER),20_000,Actionable.MODULATE,SOURCE);fluid.persist();
            var lightningStack=new ItemStack(ModItems.LIGHTNING_STORAGE_COMPONENT_II.get());
            var lightning=StorageCells.getCellInventory(lightningStack,null);
            long amount=lightning.insert(LightningKey.HIGH_VOLTAGE,5000,Actionable.MODULATE,SOURCE);lightning.persist();
            h.assertTrue(water==20_000&&amount>0,"seed real fluid/lightning cells");
            be.getInternalInventory().setItemDirect(0,fluidStack);be.getInternalInventory().setItemDirect(1,lightningStack);tick(be);
            h.assertTrue(target.amounts.get(AEFluidKey.of(Fluids.WATER))==water,"fluid batch uses native mB exactly");
            h.assertTrue(target.amounts.get(LightningKey.HIGH_VOLTAGE)==amount && be.getLastBatches()==2,
                    "base budget handles fluid and lightning together without changing their native amounts");h.succeed();
        });
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void registeredOperationUnitsApplyInBothTransferDirections(GameTestHelper h) {
        fixture(h,be->{
            var customType=new AEKeyType(ResourceLocation.fromNamespaceAndPath("ae2lt","io_test_resource"),
                    CountingKey.class,Component.literal("IO test resource")) {
                @Override public com.mojang.serialization.MapCodec<? extends AEKey> codec() { throw new UnsupportedOperationException(); }
                @Override public AEKey readFromPacket(net.minecraft.network.RegistryFriendlyByteBuf data) { throw new UnsupportedOperationException(); }
                @Override public int getAmountPerOperation() { return 4096; }
            };
            AEKey[] keys={STONE,AEFluidKey.of(Fluids.WATER),LightningKey.HIGH_VOLTAGE,new CountingKey(12345,customType)};
            long[] caps={BASE_CAP,BASE_CAP*125,BASE_CAP,BASE_CAP*4096};
            var network=new Store();mount(be,network);var from=new Store();
            for(int i=0;i<keys.length;i++)from.amounts.put(keys[i],2*caps[i]);
            be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            for(int i=0;i<keys.length;i++)h.assertTrue(network.amounts.getOrDefault(keys[i],0L)==caps[i]
                    && from.amounts.get(keys[i])==caps[i],"resource operation scale applies when emptying type "+i);
            h.assertTrue(be.getLastBatches()==4,"all resource types share the four-attempt base budget");
            var destination=new Store();setMode(be,OperationMode.FILL,FullnessMode.FULL);
            be.getInternalInventory().setItemDirect(0,cell(destination));
            h.runAfterDelay(5,()->{tick(be);
                for(int i=0;i<keys.length;i++)h.assertTrue(destination.amounts.getOrDefault(keys[i],0L)==caps[i],
                        "resource operation scale applies when filling type "+i);
                h.succeed();
            });
        });
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void maximumNativeAmountTransfersWithoutOverflow(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();
            var water=AEFluidKey.of(Fluids.WATER);from.amounts.put(STONE,Long.MAX_VALUE);from.amounts.put(water,Long.MAX_VALUE);
            be.getMatrixInventory().setItemDirect(0,new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(),8));
            be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            h.assertTrue(target.amounts.get(STONE)==Long.MAX_VALUE && target.amounts.get(water)==Long.MAX_VALUE
                    && from.amounts.isEmpty(),"item and scaled native amounts both reach long maximum without overflow");h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void sixCellsShareBudgetAndRotate(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);
            for(int i=0;i<6;i++){var from=new Store();from.amounts.put(STONE,10_000L);be.getInternalInventory().setItemDirect(i,cell(from));}
            tick(be);h.assertTrue(target.amounts.get(STONE)==40_000,"six cells share four attempts per five ticks");
            tick(be);h.assertTrue(target.amounts.get(STONE)==40_000,"same tick cannot spend budget twice");
            h.runAfterDelay(4,()->{be.updateRedstoneState();tick(be);h.assertTrue(target.amounts.get(STONE)==40_000,"alerts cannot shorten default five-tick gap");});
            h.runAfterDelay(5,()->{tick(be);h.assertTrue(target.amounts.get(STONE)==60_000,"remaining two cells served after the shared interval");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void accelerationShortensIntervalWithoutRaisingBatchLimit(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();
            BuiltInRegistries.ITEM.stream().filter(i->i!=Items.AIR).limit(200).forEach(i->from.amounts.put(AEItemKey.of(i),100L));
            be.getInternalInventory().setItemDirect(0,cell(from));
            h.assertTrue(be.getTransferInterval()==5,"default interval");
            for(int i=0;i<4;i++){
                h.assertTrue(be.getUpgrades().insertItem(i,AEItems.SPEED_CARD.stack(),false).isEmpty(),"native speed upgrade accepted");
                h.assertTrue(be.getTransferInterval()==4-i,"each card subtracts one tick");
            }
            h.assertTrue(!be.getUpgrades().insertItem(4,AEItems.SPEED_CARD.stack(),false).isEmpty(),"fifth acceleration card rejected");
            h.assertTrue(be.getUpgrades().insertItem(4,AEItems.REDSTONE_CARD.stack(),false).isEmpty(),"redstone card fits alongside maximum speed");
            h.assertTrue(be.getTransferInterval()==1,"four speed cards plus redstone retain maximum rate");tick(be);
            h.assertTrue(target.amounts.size()==4&&from.amounts.size()==196,"four attempts even at maximum speed");
            tick(be);h.assertTrue(target.amounts.size()==4,"maximum speed still rejects duplicate same-tick work");
            h.runAfterDelay(1,()->{tick(be);h.assertTrue(target.amounts.size()==8&&from.amounts.size()==192,"maximum speed processes four more types on next tick");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void removingAccelerationCannotResetCooldown(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();
            BuiltInRegistries.ITEM.stream().filter(i->i!=Items.AIR).limit(6)
                    .forEach(i->from.amounts.put(AEItemKey.of(i),1000L));
            for(int i=0;i<4;i++)be.getUpgrades().setItemDirect(i,AEItems.SPEED_CARD.stack());
            be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            be.getUpgrades().clear();
            be.getConfigManager().putSetting(Settings.FULLNESS_MODE,FullnessMode.HALF);
            be.getConfigManager().putSetting(Settings.FULLNESS_MODE,FullnessMode.EMPTY);
            var remaining=be.getInternalInventory().getStackInSlot(0);
            be.getInternalInventory().setItemDirect(0,ItemStack.EMPTY);
            be.getInternalInventory().setItemDirect(0,remaining);
            h.runAfterDelay(4,()->{tick(be);h.assertTrue(target.amounts.size()==4,"card/settings/cell changes preserve default cooldown");});
            h.runAfterDelay(5,()->{tick(be);h.assertTrue(target.amounts.size()==6,"new default interval is applied without resetting progress");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=200)
    public static void partitionedCellFindsLastKeyOnFirstCycle(GameTestHelper h) {
        fixture(h, be -> {
            var network = new Store();
            BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR).limit(1000)
                    .forEach(i -> network.amounts.put(AEItemKey.of(i), 123L));
            mount(be, network);
            var ordered = new ArrayList<AEKey>();
            for (var entry : be.getMainNode().getGrid().getStorageService().getCachedInventory()) {
                ordered.add(entry.getKey());
            }
            var target = ordered.getLast();
            var stack = AEItems.ITEM_CELL_256K.stack();
            var config = ((ICellWorkbenchItem) stack.getItem()).getConfigInventory(stack);
            config.setStack(0, new GenericStack(target, 1));
            setMode(be, OperationMode.FILL, FullnessMode.HALF);
            be.getInternalInventory().setItemDirect(0, stack);
            tick(be);
            var cell = StorageCells.getCellInventory(stack, null);
            h.assertTrue(cell.getAvailableStacks().get(target) == 123 && network.amounts.size() == 999,
                    "precise partition reaches the thousandth key in one cycle");
            h.assertTrue(network.extractCalls == 2, "only the target is simulated and extracted");
            h.succeed();
        });
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void fillIntersectsPartitionAndFilter(GameTestHelper h) {
        fixture(h, be -> {
            var network = new Store();
            var dirt = AEItemKey.of(Items.DIRT);
            var coal = AEItemKey.of(Items.COAL);
            for (var key : List.of(STONE, dirt, coal)) network.amounts.put(key, 50L);
            mount(be, network);
            var stack = AEItems.ITEM_CELL_1K.stack();
            var config = ((ICellWorkbenchItem) stack.getItem()).getConfigInventory(stack);
            config.setStack(0, new GenericStack(STONE, 1));
            config.setStack(1, new GenericStack(dirt, 1));
            be.getFilterInventory().setItemDirect(0, filter(false, false, dirt, coal));
            setMode(be, OperationMode.FILL, FullnessMode.HALF);
            be.getInternalInventory().setItemDirect(0, stack);
            tick(be);
            h.assertTrue(network.amounts.equals(Map.of(STONE, 50L, coal, 50L))
                    && StorageCells.getCellInventory(stack, null).getAvailableStacks().get(dirt) == 50,
                    "only the intersection enters the real cell");
            h.succeed();
        });
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void fuzzyFillFindsVariantsOnce(GameTestHelper h) {
        fixture(h, be -> {
            var network = new Store();
            var pick = new ItemStack(Items.DIAMOND_PICKAXE);
            var pristine = AEItemKey.of(pick.copy());
            pick.setDamageValue(25);
            var damaged = AEItemKey.of(pick);
            for (var key : List.of(STONE, pristine, damaged)) network.amounts.put(key, 10L);
            mount(be, network);
            var destination = new Store();
            be.getFilterInventory().setItemDirect(0, filter(false, true, pristine, damaged));
            setMode(be, OperationMode.FILL, FullnessMode.HALF);
            be.getInternalInventory().setItemDirect(0, cell(destination));
            tick(be);
            h.assertTrue(destination.amounts.equals(Map.of(pristine, 10L, damaged, 10L))
                    && network.extractCalls == 4, "overlapping fuzzy candidates are deduplicated");
            h.succeed();
        });
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void fillRetriesCappedKeyAndContinuesScanning(GameTestHelper h) {
        fixture(h, be -> {
            var network = new Store();
            BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR).limit(800)
                    .forEach(i -> network.amounts.put(AEItemKey.of(i), 3 * BASE_CAP));
            mount(be, network);
            var destination = new Store();
            var keys = be.getMainNode().getGrid().getStorageService().getCachedInventory();
            destination.only = keys.iterator().next().getKey();
            setMode(be, OperationMode.FILL, FullnessMode.HALF);
            be.getInternalInventory().setItemDirect(0, cell(destination));
            tick(be);
            h.assertTrue(destination.amounts.getOrDefault(destination.only, 0L) == BASE_CAP, "first capped batch");
            h.runAfterDelay(5, () -> {
                tick(be);
                h.assertTrue(destination.amounts.get(destination.only) == 2 * BASE_CAP && destination.probes == 516,
                        "retry consumes one probe and leaves the remaining probes for the cursor");
            });
            h.runAfterDelay(10, () -> {
                tick(be);
                h.assertTrue(destination.amounts.get(destination.only) == 3 * BASE_CAP && destination.probes == 774,
                        "capped key keeps progressing while the scan continues");
                h.succeed();
            });
        });
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void blockedPrefixEventuallyReachesLateNetworkKey(GameTestHelper h) {
        fixture(h,be->{
            for(int i=0;i<4;i++)be.getUpgrades().setItemDirect(i,AEItems.SPEED_CARD.stack());
            var network=new Store();BuiltInRegistries.ITEM.stream().filter(i->i!=Items.AIR).limit(300)
                    .forEach(i->network.amounts.put(AEItemKey.of(i),123L));mount(be,network);
            var ordered=new ArrayList<AEKey>();for(var e:be.getMainNode().getGrid().getStorageService().getCachedInventory())ordered.add(e.getKey());
            var destination=new Store();destination.only=ordered.getLast();
            setMode(be,OperationMode.FILL,FullnessMode.HALF);be.getInternalInventory().setItemDirect(0,cell(destination));tick(be);
            h.assertTrue(!be.getInternalInventory().getStackInSlot(0).isEmpty(),"budget exhaustion cannot prematurely eject HALF cell");
            h.assertTrue(destination.probes==256 && network.extractCalls==0,"256 local rejections without network extraction");
            h.runAfterDelay(60,()->{h.assertTrue(destination.amounts.getOrDefault(destination.only,0L)==123,"late key reached through rejected prefix");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filledOutputRetainsInputCell(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);
            for(int i=6;i<12;i++)be.getInternalInventory().setItemDirect(i,AEItems.ITEM_CELL_1K.stack());
            var from=new Store();from.amounts.put(STONE,500L);var stack=cell(from);be.getInternalInventory().setItemDirect(0,stack);tick(be);
            h.assertTrue(ItemStack.isSameItemSameComponents(be.getInternalInventory().getStackInSlot(0),stack)&&from.amounts.isEmpty(),"disk held when output full");
            be.getInternalInventory().setItemDirect(6,ItemStack.EMPTY);
            h.runAfterDelay(5,()->{tick(be);h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty(),"output removal wakes port");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void redstonePauseAndIgnore(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();from.amounts.put(STONE,500L);
            be.getUpgrades().setItemDirect(0,AEItems.REDSTONE_CARD.stack());
            be.getConfigManager().putSetting(Settings.REDSTONE_CONTROLLED,RedstoneMode.HIGH_SIGNAL);
            setMode(be,OperationMode.EMPTY,FullnessMode.HALF);be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            h.assertTrue(target.amounts.isEmpty()&&!be.getInternalInventory().getStackInSlot(0).isEmpty(),"paused port neither extracts nor ejects");
            be.getConfigManager().putSetting(Settings.REDSTONE_CONTROLLED,RedstoneMode.IGNORE);
            h.runAfterDelay(2,()->{tick(be);h.assertTrue(target.amounts.get(STONE)==500,"IGNORE works with redstone card installed");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void fullModeFillAndAutomationSides(GameTestHelper h) {
        fixture(h,be->{
            var network=new Store();network.amounts.put(STONE,1_000_000L);mount(be,network);
            be.getMatrixInventory().setItemDirect(0,new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(),1));
            var destination=new Store();destination.capacity=123456;setMode(be,OperationMode.FILL,FullnessMode.FULL);
            var stack=cell(destination);var top=be.getExposedItemHandler(be.getTop());var side=be.getExposedItemHandler(Direction.NORTH);
            h.assertTrue(top.insertItem(0,new ItemStack(Items.DIRT),false).getCount()==1,"automation rejects non-cells");
            h.assertTrue(top.insertItem(0,stack,false).isEmpty(),"top accepts cell");
            h.assertTrue(top.extractItem(0,1,false).isEmpty(),"input automation cannot pull unfinished cells");tick(be);
            h.assertTrue(destination.amounts.get(STONE)==123456&&network.amounts.get(STONE)==876544,"full mode fits available capacity");
            h.assertTrue(!side.extractItem(0,1,false).isEmpty(),"side exposes completed output cell");h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void unrefundableContentsSurviveSaveAndDismantle(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();target.rejectActual=true;mount(be,target);var from=new Store();from.amounts.put(STONE,1_000_000L);from.rejectRefund=true;
            be.getMatrixInventory().setItemDirect(0,new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(),2));
            be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            h.assertTrue(from.amounts.isEmpty()&&target.amounts.isEmpty()&&be.hasPendingTransfer(),"uncertain transfer held, not lost");
            be.getFilterInventory().setItemDirect(0,filter(false,false,AEItemKey.of(Items.DIRT)));
            var saved=be.saveWithFullMetadata(h.getLevel().registryAccess());
            var restored=new OverloadedIOPortBlockEntity(be.getBlockPos(),be.getBlockState());restored.setLevel(h.getLevel());restored.loadTag(saved,h.getLevel().registryAccess());
            h.assertTrue(restored.hasPendingTransfer(),"pending survives save/load");
            h.assertTrue(saved.contains("lastBatchTick") && restored.saveWithFullMetadata(h.getLevel().registryAccess()).getLong("lastBatchTick")==saved.getLong("lastBatchTick"),"cooldown timestamp survives save/load");
            var card=be.exportSettings(SettingsFrom.MEMORY_CARD,null);
            h.assertTrue(!card.has(ModDataComponents.IO_PORT_PENDING.get()),"memory card cannot copy owned resources");
            var drops=net.minecraft.world.level.block.Block.getDrops(be.getBlockState(),h.getLevel(),be.getBlockPos(),be);
            var drop=drops.stream().filter(s->s.is(ModBlocks.OVERLOADED_IO_PORT.asItem())).findFirst().orElseThrow();
            h.assertTrue(drop.has(ModDataComponents.IO_PORT_PENDING.get()),"ordinary break preserves pending in port item");
            var replacement=new OverloadedIOPortBlockEntity(be.getBlockPos(),be.getBlockState());replacement.setLevel(h.getLevel());
            replacement.importSettings(SettingsFrom.DISMANTLE_ITEM,drop.getComponents(),null);
            h.assertTrue(replacement.hasPendingTransfer(),"placement restores owned contents");
            target.rejectActual=false;
            h.runAfterDelay(5,()->{tick(be);h.assertTrue(!be.hasPendingTransfer()&&target.amounts.get(STONE)==1_000_000,"pending retries exactly once even after filter excludes its key");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=200)
    public static void newlyArrivedTypeIsCheckedBeforeHalfEjection(GameTestHelper h) {
        fixture(h,be->{
            for(int i=0;i<4;i++)be.getUpgrades().setItemDirect(i,AEItems.SPEED_CARD.stack());
            var network=new Store();BuiltInRegistries.ITEM.stream().filter(i->i!=Items.AIR && i!=Items.DIAMOND).limit(300)
                    .forEach(i->network.amounts.put(AEItemKey.of(i),123L));mount(be,network);
            var destination=new Store();destination.only=AEItemKey.of(Items.DIAMOND);
            setMode(be,OperationMode.FILL,FullnessMode.HALF);be.getInternalInventory().setItemDirect(0,cell(destination));tick(be);
            network.amounts.put(destination.only,456L);
            be.getMainNode().getGrid().getStorageService().invalidateCache();
            h.runAfterDelay(20,()->{
                h.assertTrue(destination.amounts.getOrDefault(destination.only,0L)==456,"key arriving during scan cannot be skipped by HALF ejection: stored="+destination.amounts+", probes="+destination.probes+", remaining="+network.amounts.get(destination.only)+", input="+be.getInternalInventory().getStackInSlot(0)+", status="+be.getStatus()+", cache="+be.getMainNode().getGrid().getStorageService().getCachedInventory().get(destination.only));h.succeed();
            });
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void nativeEnergyChargeMatchesExtendedIoAndLimitsPartialTransfers(GameTestHelper h) {
        h.setBlock(POS,ModBlocks.OVERLOADED_IO_PORT.get());h.setBlock(POS.below(),AEBlocks.ENERGY_CELL.block());
        var battery=(appeng.blockentity.networking.EnergyCellBlockEntity)h.getBlockEntity(POS.below());
        battery.injectAEPower(10000,Actionable.MODULATE);
        OverloadedIOPortBlockEntity be=h.getBlockEntity(POS);
        h.startSequence().thenWaitUntil(()->h.assertTrue(be.getMainNode().isActive(),"finite energy network boots"))
                .thenExecute(()->{
                    h.assertTrue(be.getMainNode().getNode().getIdlePowerUsage()==1,"Extended IO idle drain is 1 AE/t");
                    var target=new Store();mount(be,target);var from=new Store();from.amounts.put(STONE,1000L);
                    be.getMatrixInventory().setItemDirect(0,new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(),8));
                    var energy=be.getMainNode().getGrid().getEnergyService();double before=energy.getStoredPower();
                    be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
                    h.assertTrue(Math.abs(before-energy.getStoredPower()-1000)<0.0001,"1000 items cost exactly 1000 AE");
                    h.assertTrue(target.amounts.get(STONE)==1000L,"finite energy pays by quantity");
                    h.runAfterDelay(5,()->{
                        energy.extractAEPower(energy.getStoredPower()-20,Actionable.MODULATE,PowerMultiplier.ONE);
                        var another=new Store();another.amounts.put(STONE,1000L);
                        setMode(be,OperationMode.EMPTY,FullnessMode.HALF);be.getInternalInventory().setItemDirect(0,cell(another));
                        tick(be);
                        h.assertTrue(another.amounts.get(STONE)==980&&target.amounts.get(STONE)==1020
                                &&!be.getInternalInventory().getStackInSlot(0).isEmpty(),"low power moves only affordable items and retains HALF cell");h.succeed();
                    });
                });
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void matrixInventoryLimitsPersistsAndDrops(GameTestHelper h) {
        fixture(h,be->{
            var matrix=ModItems.LIGHTNING_COLLAPSE_MATRIX.get();
            h.assertTrue(!be.getMatrixInventory().insertItem(0,new ItemStack(Items.DIRT),false).isEmpty(),"matrix slot rejects unrelated items");
            int[] counts={0,1,7,8};
            long[] caps={BASE_CAP,268_435_456L,1L<<58,Long.MAX_VALUE};
            for(int i=0;i<counts.length;i++) {
                be.getMatrixInventory().setItemDirect(0,counts[i]==0?ItemStack.EMPTY:new ItemStack(matrix,counts[i]));
                h.assertTrue(be.getBatchLimit()==Math.min(16,4+2*counts[i]) && be.getTransferCap()==caps[i],"matrix tier and long saturation: "+counts[i]);
            }
            h.assertTrue(be.getBatchLimit()==16 && be.getTransferCap()==Long.MAX_VALUE,"eighth matrix reaches the amount and attempt limits");
            be.getMatrixInventory().clear();
            h.assertTrue(be.getMatrixInventory().insertItem(0,new ItemStack(matrix,64),true).getCount()==56
                    && be.getMatrixInventory().isEmpty(),"simulation respects eight-matrix slot capacity");
            h.assertTrue(be.getMatrixInventory().insertItem(0,new ItemStack(matrix,64),false).getCount()==56
                    && be.getMatrixCount()==8,"real inventory and menu share the eight-matrix limit");
            var saved=be.saveWithFullMetadata(h.getLevel().registryAccess());
            var restored=new OverloadedIOPortBlockEntity(be.getBlockPos(),be.getBlockState());restored.setLevel(h.getLevel());
            restored.loadTag(saved,h.getLevel().registryAccess());
            h.assertTrue(restored.getMatrixCount()==8 && restored.getBatchLimit()==16 && restored.getTransferCap()==Long.MAX_VALUE,"matrix stack and throughput survive save/load");
            var copied=new OverloadedIOPortBlockEntity(be.getBlockPos(),be.getBlockState());copied.setLevel(h.getLevel());
            copied.importSettings(SettingsFrom.MEMORY_CARD,be.exportSettings(SettingsFrom.MEMORY_CARD,null),null);
            h.assertTrue(copied.getMatrixInventory().isEmpty(),"memory card cannot duplicate matrices");
            h.getLevel().destroyBlock(be.getBlockPos(),true);
            var drops=h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(be.getBlockPos()).inflate(1));
            h.assertTrue(drops.stream().map(net.minecraft.world.entity.item.ItemEntity::getItem)
                    .filter(s->s.is(matrix)).mapToInt(ItemStack::getCount).sum()==8,"ordinary break returns all matrices exactly once");
            be.clearContent();h.assertTrue(be.getMatrixInventory().isEmpty(),"clearing block clears matrix inventory");h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void maximumMatricesShareSixteenAttemptsAcrossSixInputs(GameTestHelper h) {
        fixture(h,be->{
            be.getMatrixInventory().setItemDirect(0,new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(),8));
            for(int i=0;i<4;i++)be.getUpgrades().setItemDirect(i,AEItems.SPEED_CARD.stack());
            var target=new Store();mount(be,target);var sources=new ArrayList<Store>();
            for(int slot=0;slot<6;slot++) {
                var from=new Store();sources.add(from);
                BuiltInRegistries.ITEM.stream().filter(i->i!=Items.AIR).limit(20).forEach(i->from.amounts.put(AEItemKey.of(i),100L));
                be.getInternalInventory().setItemDirect(slot,cell(from));
            }
            // Output cells remain output cells even at maximum throughput.
            var outputStore=new Store();outputStore.amounts.put(AEItemKey.of(Items.DIAMOND),1234L);
            be.getInternalInventory().setItemDirect(6,cell(outputStore));tick(be);
            h.assertTrue(target.amounts.values().stream().mapToLong(Long::longValue).sum()==1600 && be.getLastBatches()==16,"six cells share sixteen attempts");
            h.assertTrue(sources.stream().allMatch(s->s.amounts.size()==17||s.amounts.size()==18),"all six inputs receive round-robin service");
            tick(be);h.assertTrue(target.amounts.values().stream().mapToLong(Long::longValue).sum()==1600,"same-tick alert cannot spend another sixteen attempts");
            h.runAfterDelay(1,()->{tick(be);
                h.assertTrue(target.amounts.values().stream().mapToLong(Long::longValue).sum()==3200,"next tick permits the next sixteen attempts");
                h.assertTrue(outputStore.extractCalls==0 && outputStore.amounts.get(AEItemKey.of(Items.DIAMOND))==1234,"output slots are never parallel inputs");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void matrixScanStopsAt1024BeforeHalfEjection(GameTestHelper h) {
        fixture(h,be->{
            be.getMatrixInventory().setItemDirect(0,new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(),8));
            var network=new Store();BuiltInRegistries.ITEM.stream().filter(i->i!=Items.AIR).limit(1050)
                    .forEach(i->network.amounts.put(AEItemKey.of(i),123L));mount(be,network);
            var ordered=new ArrayList<AEKey>();for(var e:be.getMainNode().getGrid().getStorageService().getCachedInventory())ordered.add(e.getKey());
            var destination=new Store();destination.only=ordered.getLast();setMode(be,OperationMode.FILL,FullnessMode.HALF);
            be.getInternalInventory().setItemDirect(0,cell(destination));tick(be);
            h.assertTrue(destination.probes==1024 && destination.amounts.isEmpty() && !be.getInternalInventory().getStackInSlot(0).isEmpty(),"1024 rejected types exhaust budget without completing HALF");
            h.runAfterDelay(5,()->{tick(be);
                h.assertTrue(destination.amounts.getOrDefault(destination.only,0L)==123 && !be.getInternalInventory().getStackInSlot(0).isEmpty(),"next round reaches late key and retains a progressing HALF cell");h.succeed();});
        });
    }
    private static ItemStack testStorageCell() {
        if (!net.neoforged.fml.ModList.get().isLoaded("neoecoae")) return AEItems.ITEM_CELL_1K.stack();
        var id = ResourceLocation.parse("neoecoae:eco_item_storage_cell_16m");
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id).orElseThrow());
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void filledCellReopensAndReturnsTheExactContents(GameTestHelper h) {
        fixture(h, be -> {
            var network = new Store();
            network.amounts.put(STONE, 317L);
            mount(be, network);
            var stack = testStorageCell();
            var inv = be.getInternalInventory();
            setMode(be, OperationMode.FILL, FullnessMode.HALF);
            h.assertTrue(inv.insertItem(0, stack, false).isEmpty(), "cell enters the real input");
            tick(be);
            var filled = inv.getStackInSlot(0);
            h.assertTrue(network.amounts.isEmpty() && filled.is(stack.getItem()), "stone moved into the cell");
            // A different stack instance forces a fresh cell lookup. No cached view may supply the contents.
            inv.setItemDirect(0, filled.copy());
            setMode(be, OperationMode.EMPTY, FullnessMode.EMPTY);
            h.runAfterDelay(be.getTransferInterval(), () -> {
                tick(be);
                h.assertTrue(inv.getStackInSlot(0).isEmpty() && inv.getStackInSlot(6).is(stack.getItem()),
                        "emptied cell ejected");
                h.assertTrue(network.amounts.equals(Map.of(STONE, 317L)), "exact round trip without residual output");
                h.succeed();
            });
        });
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void cellMenuAndInventoryAgreeOnAllInputs(GameTestHelper h) {
        fixture(h, be -> {
            var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "IoCellSlots"));
            var menu = new OverloadedIOPortMenu(7, player.getInventory(), be);
            try {
                var inputs = menu.getSlots(SlotSemantics.MACHINE_INPUT);
                var outputs = menu.getSlots(SlotSemantics.MACHINE_OUTPUT);
                h.assertTrue(inputs.size() == 6 && outputs.size() == 6, "six cell inputs and six outputs");
                var cells = new ArrayList<ItemStack>();
                cells.add(AEItems.ITEM_CELL_1K.stack());
                if (net.neoforged.fml.ModList.get().isLoaded("neoecoae")) cells.add(testStorageCell());
                for (int i = 0; i < inputs.size(); i++) {
                    var slot = inputs.get(i);
                    h.assertTrue(!slot.mayPlace(new ItemStack(Items.DIRT)), "reject non-cell in input " + i);
                    for (var stack : cells) {
                        h.assertTrue(slot.mayPlace(stack) && be.getInternalInventory().insertItem(i, stack, true).isEmpty(),
                                "menu and port accept " + stack + " in input " + i);
                        h.assertTrue(!outputs.get(i).mayPlace(stack), "reject manual insertion into output " + i);
                    }
                }
            } finally {
                menu.removed(player);
            }
            h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void menuRemovalRestoresBaseThroughput(GameTestHelper h) {
        fixture(h,be->{
            var player=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"IoMatrixRemoval"));
            for (var click : List.of(ClickType.PICKUP,ClickType.QUICK_MOVE,ClickType.SWAP,ClickType.THROW)) {
                player.getInventory().clearContent();
                be.getMatrixInventory().setItemDirect(0,new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(),8));
                var menu=new OverloadedIOPortMenu(7,player.getInventory(),be);
                player.containerMenu=menu;
                var slot=menu.getSlots(Ae2ltSlotSemantics.OVERLOADED_IO_MATRIX).getFirst();
                menu.broadcastChanges();
                h.assertTrue(menu.transferCap==Long.MAX_VALUE && menu.batchLimit==16,"installed matrices update menu");
                menu.clicked(slot.index,click==ClickType.THROW?1:0,click,player);
                menu.broadcastChanges();
                h.assertTrue(be.getMatrixInventory().isEmpty() && be.getMatrixCount()==0,
                        click+" removes matrices from the real server inventory");
                h.assertTrue(be.getTransferCap()==BASE_CAP && be.getBatchLimit()==4
                        && menu.transferCap==BASE_CAP && menu.batchLimit==4,
                        click+" restores server and menu limits");
                menu.setCarried(ItemStack.EMPTY);
                menu.removed(player);
                player.containerMenu=player.inventoryMenu;
            }
            h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void reloadingEmptyMatrixSlotClearsPreviousBonus(GameTestHelper h) {
        fixture(h,be->{
            var registries=h.getLevel().registryAccess();
            var empty=new CompoundTag();be.saveAdditional(empty,registries);
            be.getMatrixInventory().setItemDirect(0,new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(),8));
            be.getFilterInventory().setItemDirect(0,filter(false,false,STONE));
            var boosted=new CompoundTag();be.saveAdditional(boosted,registries);
            var restored=new OverloadedIOPortBlockEntity(be.getBlockPos(),be.getBlockState());
            restored.loadTag(boosted,registries);
            h.assertTrue(restored.getTransferCap()==Long.MAX_VALUE,"load boosted state first");
            restored.loadTag(empty,registries);
            h.assertTrue(restored.getMatrixInventory().isEmpty() && restored.getMatrixCount()==0
                    && restored.getTransferCap()==BASE_CAP && restored.getBatchLimit()==4,
                    "empty saved slot must replace previously installed matrices and their bonus");
            h.assertTrue(restored.getFilterInventory().isEmpty(),"empty saved filter must also replace old rules");
            h.succeed();
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void matrixChangesPreserveCooldownAndUpdateAmountCap(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();
            BuiltInRegistries.ITEM.stream().filter(i->i!=Items.AIR).limit(20)
                    .forEach(i->from.amounts.put(AEItemKey.of(i),1_000_000_000L));
            be.getInternalInventory().setItemDirect(0,cell(from));tick(be);
            h.assertTrue(target.amounts.size()==4 && target.amounts.values().stream().allMatch(n->n==BASE_CAP),
                    "zero matrices process four types at the base amount cap");
            be.getMatrixInventory().setItemDirect(0,new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(),1));tick(be);
            h.assertTrue(target.amounts.size()==4,"matrix insertion cannot reset cooldown");
            h.runAfterDelay(4,()->{tick(be);h.assertTrue(target.amounts.size()==4,"default interval still five ticks with a matrix");});
            h.runAfterDelay(5,()->{tick(be);
                // The grid may already have run this round before this explicit duplicate tick.
                h.assertTrue(target.amounts.size()==10
                        && target.amounts.values().stream().filter(n->n==268_435_456L).count()==6
                        && target.amounts.values().stream().mapToLong(Long::longValue).sum()==4*BASE_CAP+6*268_435_456L,
                        "one matrix adds two attempts and multiplies amount by thirty-two: "+target.amounts);
                h.assertTrue(!be.getInternalInventory().getStackInSlot(0).isEmpty(),"partially drained cell remains in input");
                be.getMatrixInventory().clear();tick(be);
            });
            h.runAfterDelay(10,()->{tick(be);
                h.assertTrue(target.amounts.size()==14 && target.amounts.values().stream().mapToLong(Long::longValue).sum()==8*BASE_CAP+6*268_435_456L,
                        "removal restores both limits for the next round");h.succeed();});
        });
    }
    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void cappedTransfersKeepFilteredCellUntilAllowedResourcesAreGone(GameTestHelper h) {
        fixture(h,be->{
            var target=new Store();mount(be,target);var from=new Store();var stack=cell(from);
            var dirt=AEItemKey.of(Items.DIRT);from.amounts.put(STONE,2*BASE_CAP+17);from.amounts.put(dirt,128L);
            be.getFilterInventory().setItemDirect(0,filter(false,false,STONE));be.getInternalInventory().setItemDirect(0,stack);tick(be);
            h.assertTrue(target.amounts.getOrDefault(STONE,0L)==BASE_CAP && !be.getInternalInventory().getStackInSlot(0).isEmpty(),"cap does not make a partially drained cell filtered-empty");
            h.runAfterDelay(5,()->{tick(be);h.assertTrue(target.amounts.getOrDefault(STONE,0L)==2*BASE_CAP && !be.getInternalInventory().getStackInSlot(0).isEmpty(),"second capped batch still waits for remainder");});
            h.runAfterDelay(10,()->{tick(be);
                var output=StorageCells.getCellInventory(be.getInternalInventory().getStackInSlot(6),null);
                h.assertTrue(target.amounts.getOrDefault(STONE,0L)==2*BASE_CAP+17 && be.getInternalInventory().getStackInSlot(0).isEmpty()
                        && output!=null && output.getAvailableStacks().get(dirt)==128 && output.getAvailableStacks().get(STONE)==0,"final partial batch ejects the real cell with only excluded contents");h.succeed();});
        });
    }
    @GameTest(template="lt_empty")
    public static void cappedTransferRollbackConservesRemainder(GameTestHelper h) {
        var from=new Store();var to=new Store();from.amounts.put(STONE,20_000_000L);to.rejectActual=true;
        var energy=new TestEnergy(20_000_000);
        var result=OverloadedIOTransfer.move(from,to,STONE,SOURCE,energy,BASE_CAP);
        h.assertTrue(result.inserted()==0 && result.remainder()==0 && from.amounts.get(STONE)==20_000_000
                && energy.payments==1&&energy.stored==20_000_000-BASE_CAP,"capped rejected insertion refunds the entire extracted batch");
        from.rejectRefund=true;result=OverloadedIOTransfer.move(from,to,STONE,SOURCE,UNLIMITED_POWER,BASE_CAP);
        h.assertTrue(result.remainder()==BASE_CAP && from.amounts.get(STONE)==20_000_000-BASE_CAP && to.amounts.isEmpty(),"unrefundable pending amount is capped and conserves total resources");
        var noWork=OverloadedIOTransfer.move(from,to,STONE,SOURCE,(amount,mode,multiplier)->{throw new AssertionError("zero cap must not charge");},0);
        h.assertTrue(noWork.inserted()==0 && noWork.remainder()==0,"zero cap does no work");h.succeed();
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void recipeAndMenuRegistration(GameTestHelper h) {
        var recipe=(LightningAssemblyRecipe)h.getLevel().getRecipeManager()
                .byKey(ResourceLocation.parse("ae2lt:lightning_assembly/overloaded_io_port")).orElseThrow().value();
        var inputs=new LightningAssemblyChamberInventory(null);
        inputs.setStackInSlot(0,new ItemStack(AEBlocks.IO_PORT.block(),4));
        inputs.setStackInSlot(1,AEItems.ENGINEERING_PROCESSOR.stack(64));
        inputs.setStackInSlot(2,new ItemStack(ModBlocks.OVERLOAD_MACHINE_FRAME.get(),2));
        h.assertTrue(!recipe.matches(LightningAssemblyRecipeInput.fromInventory(inputs),h.getLevel()),"overload singularity is required");
        inputs.setStackInSlot(3,new ItemStack(ModItems.OVERLOAD_SINGULARITY.get()));
        h.assertTrue(recipe.matches(LightningAssemblyRecipeInput.fromInventory(inputs),h.getLevel()),
                "four IO ports, sixty-four engineering processors, two frames and one overload singularity match");
        h.assertTrue(ModMenuTypes.OVERLOADED_IO_PORT.get()==com.moakiee.ae2lt.menu.OverloadedIOPortMenu.TYPE,"menu registered");
        fixture(h,be->{h.assertTrue(h.getLevel().getCapability(Capabilities.ItemHandler.BLOCK,be.getBlockPos(),Direction.UP)!=null,"item capability registered");h.succeed();});
    }

    private static ItemStack smartIdFilter(String pattern) {
        var stack = new ItemStack(ModItems.SMART_FILTER.get());
        var doc = new CompoundTag();
        doc.putInt("version", 1);
        var rules = new net.minecraft.nbt.ListTag();
        var row = new CompoundTag();
        row.putInt("group", 0);
        row.putString("kind", "id");
        row.putBoolean("fluid", false);
        row.putString("field", pattern);
        row.putString("op", "");
        row.putString("value", "");
        rules.add(row);
        doc.put("rules", rules);
        stack.set(ModDataComponents.SMART_FILTER.get(), CustomData.of(doc));
        return stack;
    }

    @GameTest(template="lt_empty",timeoutTicks=160)
    public static void smartFilterDrainsAndFillsByWildcardAndEjectsOnEmpty(GameTestHelper h) {
        fixture(h, be -> {
            var iron = AEItemKey.of(Items.IRON_INGOT);
            var dirt = AEItemKey.of(Items.DIRT);
            var target = new Store();
            mount(be, target);
            var from = new Store();
            from.amounts.put(dirt, 32L);
            from.amounts.put(iron, 64L);
            from.amounts.put(STONE, 16L);
            be.getFilterInventory().setItemDirect(0, smartIdFilter("minecraft:iron_*"));
            be.getInternalInventory().setItemDirect(0, cell(from));
            tick(be);
            h.runAfterDelay(6, () -> {
                tick(be);
                h.assertTrue(target.amounts.getOrDefault(iron, 0L) == 64L
                        && target.amounts.getOrDefault(dirt, 0L) == 0L
                        && target.amounts.getOrDefault(STONE, 0L) == 0L,
                        "smart filter must drain only matching wildcard keys: " + target.amounts);
                h.assertTrue(be.getInternalInventory().getStackInSlot(0).isEmpty()
                        && !be.getInternalInventory().getStackInSlot(6).isEmpty(),
                        "EMPTY mode must eject cell once all matching keys are drained");
                // Switch to FILL mode and pull only iron back into a fresh cell.
                target.amounts.put(dirt, 50L);
                be.getInternalInventory().setItemDirect(6, ItemStack.EMPTY);
                be.getConfigManager().putSetting(Settings.OPERATION_MODE, OperationMode.FILL);
                var dest = new Store();
                be.getInternalInventory().setItemDirect(0, cell(dest));
                tick(be);
                h.runAfterDelay(6, () -> {
                    tick(be);
                    h.assertTrue(dest.amounts.getOrDefault(iron, 0L) == 64L
                            && dest.amounts.getOrDefault(dirt, 0L) == 0L,
                            "FILL mode with smart filter must only pull matching keys: " + dest.amounts);
                    // Invalid smart filter blocks IO Port safely.
                    var broken = new ItemStack(ModItems.SMART_FILTER.get());
                    var bad = new CompoundTag();
                    bad.putInt("version", 99);
                    broken.set(ModDataComponents.SMART_FILTER.get(), CustomData.of(bad));
                    be.getFilterInventory().setItemDirect(0, broken);
                    be.getConfigManager().putSetting(Settings.OPERATION_MODE, OperationMode.EMPTY);
                    var untouched = new Store();
                    untouched.amounts.put(iron, 10L);
                    be.getInternalInventory().setItemDirect(0, cell(untouched));
                    h.runAfterDelay(6, () -> {
                        tick(be);
                        h.assertTrue(be.getStatus() == OverloadedIOPortBlockEntity.Status.BLOCKED
                                && untouched.amounts.getOrDefault(iron, 0L) == 10L,
                                "invalid smart filter must block IO Port without moving items");
                        h.succeed();
                    });
                });
            });
        });
    }
}
