package com.moakiee.ae2lt.arc;

import appeng.api.AECapabilities;
import com.moakiee.ae2lt.arc.block.ArcStandBlock;
import com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.api.AE2LTCapabilities;
import com.moakiee.ae2lt.arc.block.ArcBallastBlock;
import com.moakiee.ae2lt.arc.block.ArcBlankBlock;
import com.moakiee.ae2lt.arc.block.ArcRedstoneBlock;
import com.moakiee.ae2lt.arc.block.ArcSensorBlock;
import com.moakiee.ae2lt.arc.block.ArcConductorBlock;
import com.moakiee.ae2lt.arc.block.ArcDeflectorBlock;
import com.moakiee.ae2lt.arc.block.ArcDischargerBlock;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.block.ArcInsulatorBlock;
import com.moakiee.ae2lt.arc.block.ArcPrismBlock;
import com.moakiee.ae2lt.arc.block.ArcProductBlock;
import com.moakiee.ae2lt.arc.block.ArcFirmamentCoreBlock;
import com.moakiee.ae2lt.arc.block.ArcScorchedBlock;
import com.moakiee.ae2lt.arc.block.ArcSequencerBlock;
import com.moakiee.ae2lt.arc.block.InstantDischargeMatrixBlock;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcSensorBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcSequencerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.item.ArcAnalyzerItem;
import com.moakiee.ae2lt.arc.menu.ArcDischargerMenu;
import com.moakiee.ae2lt.arc.menu.ArcSequencerMenu;
import com.moakiee.ae2lt.me.GridLightningEnergyHandler;
import com.moakiee.ae2lt.recipe.compat.LegacyBlockEntityTypes;
import com.moakiee.ae2lt.util.LegacyTransferBridge;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Function;

/**
 * Self-contained registration hub for all World Arc Processing blocks, items,
 * block entities, menu types, and capabilities.
 */
public final class ArcRegistration {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AE2LightningTech.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AE2LightningTech.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, AE2LightningTech.MODID);
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, AE2LightningTech.MODID);

    // --- Basic circuit & optical blocks ---
    public static final DeferredBlock<ArcDischargerBlock> ARC_DISCHARGER = registerBlock("arc_discharger",
            id -> new ArcDischargerBlock(metalProps(id, 4.0F, 12.0F)
                    .lightLevel(s -> s.getValue(ArcDischargerBlock.SURGE) ? 14 : s.getValue(ArcDischargerBlock.ACTIVE) ? 9 : 0)));

    public static final DeferredBlock<ArcConductorBlock> ARC_CONDUCTOR = registerBlock("arc_conductor",
            id -> new ArcConductorBlock(metalProps(id, 2.5F, 6.0F).noOcclusion()
                    .lightLevel(s -> s.getValue(ArcConductorBlock.POWERED) ? 5 : 0)));

    public static final DeferredBlock<ArcElectrodeBlock> ARC_POSITIVE_ELECTRODE = registerBlock("arc_positive_electrode",
            id -> new ArcElectrodeBlock(metalProps(id, 3.0F, 8.0F)
                    .lightLevel(s -> s.getValue(ArcElectrodeBlock.POWERED) ? 7 : 0), true));

    public static final DeferredBlock<ArcElectrodeBlock> ARC_NEGATIVE_ELECTRODE = registerBlock("arc_negative_electrode",
            id -> new ArcElectrodeBlock(metalProps(id, 3.0F, 8.0F)
                    .lightLevel(s -> s.getValue(ArcElectrodeBlock.POWERED) ? 5 : 0), false));

    public static final DeferredBlock<ArcInsulatorBlock> ARC_INSULATOR = registerBlock("arc_insulator",
            id -> new ArcInsulatorBlock(blockProps(id)
                    .strength(3.0F, 8.0F).sound(SoundType.DEEPSLATE).requiresCorrectToolForDrops()));

    public static final DeferredBlock<ArcPrismBlock> ARC_PRISM = registerBlock("arc_prism",
            id -> new ArcPrismBlock(blockProps(id)
                    .strength(2.5F, 6.0F).sound(SoundType.AMETHYST).requiresCorrectToolForDrops().lightLevel(s -> 4)));

    public static final DeferredBlock<ArcBallastBlock> ARC_HIGH_RESISTANCE_LATTICE = registerBlock("arc_high_resistance_lattice",
            id -> new ArcBallastBlock(metalProps(id, 3.0F, 8.0F)));

    public static final DeferredBlock<ArcSequencerBlock> ARC_SEQUENCER = registerBlock("arc_sequencer",
            id -> new ArcSequencerBlock(metalProps(id, 3.0F, 8.0F)
                    .lightLevel(s -> s.getValue(ArcSequencerBlock.ACTIVE) ? 7 : 0)));

    public static final DeferredBlock<ArcStandBlock> ARC_STAND = registerBlock("arc_stand",
            id -> new ArcStandBlock(metalProps(id, 2.5F, 6.0F)));

    public static final DeferredBlock<ArcSensorBlock> ARC_SENSOR = registerBlock("arc_sensor",
            id -> new ArcSensorBlock(metalProps(id, 2.5F, 6.0F).noOcclusion().isRedstoneConductor((s, l, p) -> false)));

    public static final DeferredBlock<ArcRedstoneBlock> ARC_BREAKER = registerBlock("arc_breaker",
            id -> new ArcRedstoneBlock(metalProps(id, 3.0F, 8.0F)
                    .lightLevel(s -> s.getValue(ArcRedstoneBlock.ACTIVE) ? 7 : 0)));

    public static final DeferredBlock<ArcElectrodeBlock> BREAKDOWN_ARC_ELECTRODE = registerBlock("breakdown_arc_electrode",
            id -> new ArcElectrodeBlock(metalProps(id, 4.5F, 15.0F).noOcclusion()
                    .lightLevel(s -> s.getValue(ArcElectrodeBlock.POWERED) ? 8 : 0), true));

    public static final DeferredBlock<ArcDeflectorBlock> ARC_DEFLECTOR = registerBlock("arc_deflector",
            id -> new ArcDeflectorBlock(metalProps(id, 4.5F, 15.0F)
                    .lightLevel(s -> s.getValue(ArcDeflectorBlock.ACTIVE) ? 10 : 2)));

    public static final DeferredBlock<InstantDischargeMatrixBlock> INSTANT_DISCHARGE_MATRIX = registerBlock("instant_discharge_matrix",
            id -> new InstantDischargeMatrixBlock(metalProps(id, 5.0F, 18.0F).lightLevel(s -> 8)));

    // --- T1-T5 Blanks (arc-permeable raw materials) ---
    public static final DeferredBlock<ArcBlankBlock> IONIZED_ALLOY_BLANK = registerBlock("ionized_alloy_blank",
            id -> new ArcBlankBlock(metalProps(id, 2.0F, 6.0F), false, true));

    public static final DeferredBlock<ArcBlankBlock> PHASE_CRYSTAL_BLANK = registerBlock("phase_crystal_blank",
            id -> new ArcBlankBlock(crystalProps(id, 2.5F, 6.0F), false));

    public static final DeferredBlock<ArcBlankBlock> PHASE_CORE_BLANK = registerBlock("phase_core_blank",
            id -> new ArcBlankBlock(crystalProps(id, 3.0F, 8.0F), false));

    public static final DeferredBlock<ArcBlankBlock> FIRMAMENT_ARC_BLANK = registerBlock("firmament_arc_blank",
            id -> new ArcBlankBlock(crystalProps(id, 3.5F, 10.0F)
                    .lightLevel(s -> s.getValue(ArcBlankBlock.HEAT) * 6), true));

    public static final DeferredBlock<ArcBlankBlock> CELESTIAL_BLANK = registerBlock("celestial_blank",
            id -> new ArcBlankBlock(crystalProps(id, 4.0F, 12.0F)
                    .lightLevel(s -> s.getValue(ArcBlankBlock.HEAT) * 6), true));

    // --- T1-T5 Formed products (with live topological feedback) ---
    public static final DeferredBlock<ArcProductBlock> IONIZED_ALLOY_BLOCK = registerBlock("ionized_alloy_block",
            id -> new ArcProductBlock(metalProps(id, 4.0F, 12.0F).lightLevel(s -> 5), ArcProductBehavior.CONDUCTOR_BRIDGE));

    public static final DeferredBlock<ArcProductBlock> PHASE_CRYSTAL_BLOCK = registerBlock("phase_crystal_block",
            id -> new ArcProductBlock(crystalProps(id, 4.0F, 12.0F).lightLevel(s -> 7), ArcProductBehavior.INSULATOR));

    public static final DeferredBlock<ArcProductBlock> PHASE_CORE_BLOCK = registerBlock("phase_core_block",
            id -> new ArcProductBlock(crystalProps(id, 4.5F, 14.0F).lightLevel(s -> 12), ArcProductBehavior.IONIZING_CATALYST));

    public static final DeferredBlock<ArcFirmamentCoreBlock> FIRMAMENT_ARC_CORE_BLOCK = registerBlock("firmament_arc_core_block",
            id -> new ArcFirmamentCoreBlock(crystalProps(id, 4.5F, 14.0F).lightLevel(s -> 10)));

    public static final DeferredBlock<ArcProductBlock> CELESTIAL_SINGULARITY_CORE_BLOCK = registerBlock("celestial_singularity_core_block",
            id -> new ArcProductBlock(crystalProps(id, 5.5F, 20.0F).lightLevel(s -> 15), ArcProductBehavior.INSULATOR));

    // --- Scorched detuned waste blocks (recoverable 100% via annealing) ---
    public static final DeferredBlock<ArcScorchedBlock> SCORCHED_FIRMAMENT_ARC_BLANK = registerBlock("scorched_firmament_arc_blank",
            id -> new ArcScorchedBlock(blockProps(id)
                    .strength(3.0F, 6.0F).sound(SoundType.BASALT).requiresCorrectToolForDrops()));

    public static final DeferredBlock<ArcScorchedBlock> SCORCHED_CELESTIAL_BLANK = registerBlock("scorched_celestial_blank",
            id -> new ArcScorchedBlock(blockProps(id)
                    .strength(3.5F, 8.0F).sound(SoundType.BASALT).requiresCorrectToolForDrops()));

    public static final DeferredItem<Item> ARC_PROCESS_CORE = ITEMS.register("large_factory_arc_process_core",
            id -> new Item(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).stacksTo(1)));

    // --- Handheld Tool ---
    public static final DeferredItem<ArcAnalyzerItem> ARC_ANALYZER = ITEMS.register("arc_analyzer",
            id -> new ArcAnalyzerItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id))));

    // --- Block Entities ---
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArcDischargerBlockEntity>> ARC_DISCHARGER_BE =
            BLOCK_ENTITIES.register("arc_discharger",
                    () -> LegacyBlockEntityTypes.of(ArcDischargerBlockEntity::new, ARC_DISCHARGER.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArcSequencerBlockEntity>> ARC_SEQUENCER_BE =
            BLOCK_ENTITIES.register("arc_sequencer",
                    () -> LegacyBlockEntityTypes.of(ArcSequencerBlockEntity::new, ARC_SEQUENCER.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArcStandBlockEntity>> ARC_STAND_BE =
            BLOCK_ENTITIES.register("arc_stand",
                    () -> LegacyBlockEntityTypes.of(ArcStandBlockEntity::new, ARC_STAND.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArcSensorBlockEntity>> ARC_SENSOR_BE =
            BLOCK_ENTITIES.register("arc_sensor",
                    () -> LegacyBlockEntityTypes.of(ArcSensorBlockEntity::new, ARC_SENSOR.get()));

    // --- Menus ---
    public static final DeferredHolder<MenuType<?>, MenuType<ArcDischargerMenu>> ARC_DISCHARGER_MENU =
            MENUS.register("arc_discharger", () -> IMenuTypeExtension.create(ArcDischargerMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<ArcSequencerMenu>> ARC_SEQUENCER_MENU =
            MENUS.register("arc_sequencer", () -> IMenuTypeExtension.create(ArcSequencerMenu::new));

    private ArcRegistration() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        MENUS.register(modEventBus);
        modEventBus.addListener(ArcRegistration::registerCapabilities);
        com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders.register();
    }

    public static void populateCreativeTab(CreativeModeTab.Output output) {
        output.accept(ARC_ANALYZER);
        output.accept(ARC_PROCESS_CORE);
        output.accept(ARC_DISCHARGER);
        output.accept(ARC_CONDUCTOR);
        output.accept(ARC_POSITIVE_ELECTRODE);
        output.accept(ARC_NEGATIVE_ELECTRODE);
        output.accept(ARC_INSULATOR);
        output.accept(ARC_PRISM);
        output.accept(ARC_HIGH_RESISTANCE_LATTICE);
        output.accept(ARC_SEQUENCER);
        output.accept(ARC_SENSOR);
        output.accept(ARC_STAND);
        output.accept(ARC_BREAKER);
        output.accept(BREAKDOWN_ARC_ELECTRODE);
        output.accept(ARC_DEFLECTOR);
        output.accept(INSTANT_DISCHARGE_MATRIX);
        output.accept(IONIZED_ALLOY_BLANK);
        output.accept(IONIZED_ALLOY_BLOCK);
        output.accept(PHASE_CRYSTAL_BLANK);
        output.accept(PHASE_CRYSTAL_BLOCK);
        output.accept(PHASE_CORE_BLANK);
        output.accept(PHASE_CORE_BLOCK);
        output.accept(FIRMAMENT_ARC_BLANK);
        output.accept(FIRMAMENT_ARC_CORE_BLOCK);
        output.accept(SCORCHED_FIRMAMENT_ARC_BLANK);
        output.accept(CELESTIAL_BLANK);
        output.accept(CELESTIAL_SINGULARITY_CORE_BLOCK);
        output.accept(SCORCHED_CELESTIAL_BLANK);
    }

    public static List<DeferredBlock<? extends Block>> allBlocks() {
        return List.of(
                ARC_DISCHARGER, ARC_CONDUCTOR, ARC_POSITIVE_ELECTRODE, ARC_NEGATIVE_ELECTRODE,
                ARC_INSULATOR, ARC_PRISM, ARC_HIGH_RESISTANCE_LATTICE, ARC_SEQUENCER,
                ARC_SENSOR, ARC_STAND, ARC_BREAKER, BREAKDOWN_ARC_ELECTRODE, ARC_DEFLECTOR, INSTANT_DISCHARGE_MATRIX,
                IONIZED_ALLOY_BLANK, PHASE_CRYSTAL_BLANK, PHASE_CORE_BLANK, FIRMAMENT_ARC_BLANK, CELESTIAL_BLANK,
                IONIZED_ALLOY_BLOCK, PHASE_CRYSTAL_BLOCK, PHASE_CORE_BLOCK, FIRMAMENT_ARC_CORE_BLOCK, CELESTIAL_SINGULARITY_CORE_BLOCK,
                SCORCHED_FIRMAMENT_ARC_BLANK, SCORCHED_CELESTIAL_BLANK
        );
    }

    public static AbstractContainerMenu createDischargerMenu(int containerId, Inventory inv, ArcDischargerBlockEntity be) {
        return new ArcDischargerMenu(containerId, inv, be.getBlockPos());
    }

    public static AbstractContainerMenu createSequencerMenu(int containerId, Inventory inv, ArcSequencerBlockEntity be) {
        return new ArcSequencerMenu(containerId, inv, be.getBlockPos());
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Item.BLOCK, ARC_STAND_BE.get(), (be, side) -> LegacyTransferBridge.items(be));
        event.registerBlockEntity(
                AECapabilities.IN_WORLD_GRID_NODE_HOST,
                ARC_DISCHARGER_BE.get(),
                (be, side) -> be);
        event.registerBlockEntity(
                Capabilities.Energy.BLOCK,
                ARC_DISCHARGER_BE.get(),
                (be, side) -> LegacyTransferBridge.energy(be.getEnergyStorage()));
        event.registerBlockEntity(
                AE2LTCapabilities.LIGHTNING_ENERGY_BLOCK,
                ARC_DISCHARGER_BE.get(),
                (be, side) -> new GridLightningEnergyHandler(be));
    }

    private static <T extends Block> DeferredBlock<T> registerBlock(String name, Function<Identifier, T> factory) {
        DeferredBlock<T> block = BLOCKS.register(name, factory);
        ITEMS.register(name, id -> new BlockItem(block.get(),
                new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        return block;
    }

    private static BlockBehaviour.Properties blockProps(Identifier id) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id));
    }

    private static BlockBehaviour.Properties metalProps(Identifier id, float destroyTime, float explosionResistance) {
        return blockProps(id)
                .strength(destroyTime, explosionResistance)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops();
    }

    private static BlockBehaviour.Properties crystalProps(Identifier id, float destroyTime, float explosionResistance) {
        return blockProps(id)
                .strength(destroyTime, explosionResistance)
                .sound(SoundType.AMETHYST)
                .requiresCorrectToolForDrops();
    }
}
