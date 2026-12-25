package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.block.ArcBallastBlock;
import com.moakiee.ae2lt.arc.block.ArcBlankBlock;
import com.moakiee.ae2lt.arc.block.ArcConductorBlock;
import com.moakiee.ae2lt.arc.block.ArcDeflectorBlock;
import com.moakiee.ae2lt.arc.block.ArcDischargerBlock;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.block.ArcFirmamentCoreBlock;
import com.moakiee.ae2lt.arc.block.ArcInsulatorBlock;
import com.moakiee.ae2lt.arc.block.ArcPrismBlock;
import com.moakiee.ae2lt.arc.block.ArcProductBlock;
import com.moakiee.ae2lt.arc.block.ArcScorchedBlock;
import com.moakiee.ae2lt.arc.block.ArcSequencerBlock;
import com.moakiee.ae2lt.arc.block.InstantDischargeMatrixBlock;
import com.moakiee.ae2lt.arc.block.ProgrammableElectrodeBlock;
import com.moakiee.ae2lt.arc.blockentity.ArcDeflectorBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcSequencerBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ProgrammableElectrodeBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.item.ArcAnalyzerItem;
import com.moakiee.ae2lt.arc.menu.ArcDeflectorMenu;
import com.moakiee.ae2lt.arc.menu.ArcDischargerMenu;
import com.moakiee.ae2lt.arc.menu.ArcSequencerMenu;
import com.moakiee.ae2lt.arc.menu.ProgrammableElectrodeMenu;
import net.minecraft.core.registries.Registries;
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
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.function.Supplier;

/**
 * Self-contained registration hub for all World Arc Processing (v4) blocks, items,
 * block entities, and menu types on Forge 1.20.1.
 */
public final class ArcRegistration {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, AE2LightningTech.MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, AE2LightningTech.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, AE2LightningTech.MODID);
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, AE2LightningTech.MODID);

    // --- Basic circuit & optical blocks ---
    public static final RegistryObject<ArcDischargerBlock> ARC_DISCHARGER = registerBlock("arc_discharger",
            () -> new ArcDischargerBlock(metalProps(4.0F, 12.0F)
                    .lightLevel(s -> s.getValue(ArcDischargerBlock.SURGE) ? 14 : s.getValue(ArcDischargerBlock.ACTIVE) ? 9 : 0)));

    public static final RegistryObject<ArcConductorBlock> ARC_CONDUCTOR = registerBlock("arc_conductor",
            () -> new ArcConductorBlock(metalProps(2.5F, 6.0F).noOcclusion()
                    .lightLevel(s -> s.getValue(ArcConductorBlock.POWERED) ? 5 : 0)));

    public static final RegistryObject<ArcElectrodeBlock> ARC_POSITIVE_ELECTRODE = registerBlock("arc_positive_electrode",
            () -> new ArcElectrodeBlock(metalProps(3.0F, 8.0F)
                    .lightLevel(s -> s.getValue(ArcElectrodeBlock.POWERED) ? 7 : 0), true));

    public static final RegistryObject<ArcElectrodeBlock> ARC_NEGATIVE_ELECTRODE = registerBlock("arc_negative_electrode",
            () -> new ArcElectrodeBlock(metalProps(3.0F, 8.0F)
                    .lightLevel(s -> s.getValue(ArcElectrodeBlock.POWERED) ? 5 : 0), false));

    public static final RegistryObject<ArcInsulatorBlock> ARC_INSULATOR = registerBlock("arc_insulator",
            () -> new ArcInsulatorBlock(BlockBehaviour.Properties.of()
                    .strength(3.0F, 8.0F).sound(SoundType.DEEPSLATE).requiresCorrectToolForDrops()));

    public static final RegistryObject<ArcPrismBlock> ARC_PRISM = registerBlock("arc_prism",
            () -> new ArcPrismBlock(BlockBehaviour.Properties.of()
                    .strength(2.5F, 6.0F).sound(SoundType.AMETHYST).requiresCorrectToolForDrops().lightLevel(s -> 4)));

    public static final RegistryObject<ArcBallastBlock> ARC_HIGH_RESISTANCE_LATTICE = registerBlock("arc_high_resistance_lattice",
            () -> new ArcBallastBlock(metalProps(3.0F, 8.0F)));

    public static final RegistryObject<ArcSequencerBlock> ARC_SEQUENCER = registerBlock("arc_sequencer",
            () -> new ArcSequencerBlock(metalProps(3.0F, 8.0F)
                    .lightLevel(s -> s.getValue(ArcSequencerBlock.ACTIVE) ? 7 : 0)));

    // --- Official high-tier devices ---
    public static final RegistryObject<ProgrammableElectrodeBlock> PROGRAMMABLE_ARC_ELECTRODE = registerBlock("programmable_arc_electrode",
            () -> new ProgrammableElectrodeBlock(metalProps(4.5F, 15.0F)
                    .lightLevel(s -> s.getValue(ProgrammableElectrodeBlock.ACTIVE) ? 8 : 0)));

    public static final RegistryObject<ArcDeflectorBlock> ARC_DEFLECTOR = registerBlock("arc_deflector",
            () -> new ArcDeflectorBlock(metalProps(4.5F, 15.0F)
                    .lightLevel(s -> s.getValue(ArcDeflectorBlock.ACTIVE) ? 10 : 2)));

    public static final RegistryObject<InstantDischargeMatrixBlock> INSTANT_DISCHARGE_MATRIX = registerBlock("instant_discharge_matrix",
            () -> new InstantDischargeMatrixBlock(metalProps(5.0F, 18.0F).lightLevel(s -> 8)));

    // --- T1-T5 Blanks (arc-permeable raw materials) ---
    public static final RegistryObject<ArcBlankBlock> IONIZED_ALLOY_BLANK = registerBlock("ionized_alloy_blank",
            () -> new ArcBlankBlock(metalProps(2.0F, 6.0F), false));

    public static final RegistryObject<ArcBlankBlock> PHASE_CRYSTAL_BLANK = registerBlock("phase_crystal_blank",
            () -> new ArcBlankBlock(crystalProps(2.5F, 6.0F), false));

    public static final RegistryObject<ArcBlankBlock> PHASE_CORE_BLANK = registerBlock("phase_core_blank",
            () -> new ArcBlankBlock(crystalProps(3.0F, 8.0F), false));

    public static final RegistryObject<ArcBlankBlock> FIRMAMENT_ARC_BLANK = registerBlock("firmament_arc_blank",
            () -> new ArcBlankBlock(crystalProps(3.5F, 10.0F)
                    .lightLevel(s -> s.getValue(ArcBlankBlock.HEAT) * 6), true));

    public static final RegistryObject<ArcBlankBlock> CELESTIAL_BLANK = registerBlock("celestial_blank",
            () -> new ArcBlankBlock(crystalProps(4.0F, 12.0F)
                    .lightLevel(s -> s.getValue(ArcBlankBlock.HEAT) * 6), true));

    // --- T1-T5 Formed products (with live topological feedback) ---
    public static final RegistryObject<ArcProductBlock> IONIZED_ALLOY_BLOCK = registerBlock("ionized_alloy_block",
            () -> new ArcProductBlock(metalProps(4.0F, 12.0F).lightLevel(s -> 5), ArcProductBehavior.CONDUCTOR_BRIDGE));

    public static final RegistryObject<ArcProductBlock> PHASE_CRYSTAL_BLOCK = registerBlock("phase_crystal_block",
            () -> new ArcProductBlock(crystalProps(4.0F, 12.0F).lightLevel(s -> 7), ArcProductBehavior.INSULATOR));

    public static final RegistryObject<ArcProductBlock> PHASE_CORE_BLOCK = registerBlock("phase_core_block",
            () -> new ArcProductBlock(crystalProps(4.5F, 14.0F).lightLevel(s -> 12), ArcProductBehavior.IONIZING_CATALYST));

    public static final RegistryObject<ArcFirmamentCoreBlock> FIRMAMENT_ARC_CORE_BLOCK = registerBlock("firmament_arc_core_block",
            () -> new ArcFirmamentCoreBlock(crystalProps(4.5F, 14.0F).lightLevel(s -> 10)));

    public static final RegistryObject<ArcProductBlock> CELESTIAL_SINGULARITY_CORE_BLOCK = registerBlock("celestial_singularity_core_block",
            () -> new ArcProductBlock(crystalProps(5.5F, 20.0F).lightLevel(s -> 15), ArcProductBehavior.INSULATOR));

    // --- Scorched detuned waste blocks (recoverable 100% via annealing) ---
    public static final RegistryObject<ArcScorchedBlock> SCORCHED_FIRMAMENT_ARC_BLANK = registerBlock("scorched_firmament_arc_blank",
            () -> new ArcScorchedBlock(BlockBehaviour.Properties.of()
                    .strength(3.0F, 6.0F).sound(SoundType.BASALT).requiresCorrectToolForDrops()));

    public static final RegistryObject<ArcScorchedBlock> SCORCHED_CELESTIAL_BLANK = registerBlock("scorched_celestial_blank",
            () -> new ArcScorchedBlock(BlockBehaviour.Properties.of()
                    .strength(3.5F, 8.0F).sound(SoundType.BASALT).requiresCorrectToolForDrops()));

    // --- Handheld Tool ---
    public static final RegistryObject<ArcAnalyzerItem> ARC_ANALYZER = ITEMS.register("arc_analyzer",
            () -> new ArcAnalyzerItem(new Item.Properties()));

    // --- Block Entities ---
    public static final RegistryObject<BlockEntityType<ArcDischargerBlockEntity>> ARC_DISCHARGER_BE =
            BLOCK_ENTITIES.register("arc_discharger",
                    () -> BlockEntityType.Builder.of(ArcDischargerBlockEntity::new, ARC_DISCHARGER.get()).build(null));

    public static final RegistryObject<BlockEntityType<ArcSequencerBlockEntity>> ARC_SEQUENCER_BE =
            BLOCK_ENTITIES.register("arc_sequencer",
                    () -> BlockEntityType.Builder.of(ArcSequencerBlockEntity::new, ARC_SEQUENCER.get()).build(null));

    public static final RegistryObject<BlockEntityType<ProgrammableElectrodeBlockEntity>> PROGRAMMABLE_ELECTRODE_BE =
            BLOCK_ENTITIES.register("programmable_arc_electrode",
                    () -> BlockEntityType.Builder.of(ProgrammableElectrodeBlockEntity::new, PROGRAMMABLE_ARC_ELECTRODE.get()).build(null));

    public static final RegistryObject<BlockEntityType<ArcDeflectorBlockEntity>> ARC_DEFLECTOR_BE =
            BLOCK_ENTITIES.register("arc_deflector",
                    () -> BlockEntityType.Builder.of(ArcDeflectorBlockEntity::new, ARC_DEFLECTOR.get()).build(null));

    // --- Menus ---
    public static final RegistryObject<MenuType<ArcDischargerMenu>> ARC_DISCHARGER_MENU =
            MENUS.register("arc_discharger", () -> IForgeMenuType.create(ArcDischargerMenu::new));

    public static final RegistryObject<MenuType<ArcSequencerMenu>> ARC_SEQUENCER_MENU =
            MENUS.register("arc_sequencer", () -> IForgeMenuType.create(ArcSequencerMenu::new));

    public static final RegistryObject<MenuType<ProgrammableElectrodeMenu>> PROGRAMMABLE_ELECTRODE_MENU =
            MENUS.register("programmable_arc_electrode", () -> IForgeMenuType.create(ProgrammableElectrodeMenu::new));

    public static final RegistryObject<MenuType<ArcDeflectorMenu>> ARC_DEFLECTOR_MENU =
            MENUS.register("arc_deflector", () -> IForgeMenuType.create(ArcDeflectorMenu::new));

    private ArcRegistration() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        MENUS.register(modEventBus);
    }

    public static void populateCreativeTab(CreativeModeTab.Output output) {
        output.accept(ARC_ANALYZER.get());
        output.accept(ARC_DISCHARGER.get());
        output.accept(ARC_CONDUCTOR.get());
        output.accept(ARC_POSITIVE_ELECTRODE.get());
        output.accept(ARC_NEGATIVE_ELECTRODE.get());
        output.accept(ARC_INSULATOR.get());
        output.accept(ARC_PRISM.get());
        output.accept(ARC_HIGH_RESISTANCE_LATTICE.get());
        output.accept(ARC_SEQUENCER.get());
        output.accept(PROGRAMMABLE_ARC_ELECTRODE.get());
        output.accept(ARC_DEFLECTOR.get());
        output.accept(INSTANT_DISCHARGE_MATRIX.get());
        output.accept(IONIZED_ALLOY_BLANK.get());
        output.accept(IONIZED_ALLOY_BLOCK.get());
        output.accept(PHASE_CRYSTAL_BLANK.get());
        output.accept(PHASE_CRYSTAL_BLOCK.get());
        output.accept(PHASE_CORE_BLANK.get());
        output.accept(PHASE_CORE_BLOCK.get());
        output.accept(FIRMAMENT_ARC_BLANK.get());
        output.accept(FIRMAMENT_ARC_CORE_BLOCK.get());
        output.accept(SCORCHED_FIRMAMENT_ARC_BLANK.get());
        output.accept(CELESTIAL_BLANK.get());
        output.accept(CELESTIAL_SINGULARITY_CORE_BLOCK.get());
        output.accept(SCORCHED_CELESTIAL_BLANK.get());
    }

    public static List<RegistryObject<? extends Block>> allBlocks() {
        return List.of(
                ARC_DISCHARGER, ARC_CONDUCTOR, ARC_POSITIVE_ELECTRODE, ARC_NEGATIVE_ELECTRODE,
                ARC_INSULATOR, ARC_PRISM, ARC_HIGH_RESISTANCE_LATTICE, ARC_SEQUENCER,
                PROGRAMMABLE_ARC_ELECTRODE, ARC_DEFLECTOR, INSTANT_DISCHARGE_MATRIX,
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

    public static AbstractContainerMenu createProgrammableElectrodeMenu(int containerId, Inventory inv, ProgrammableElectrodeBlockEntity be) {
        return new ProgrammableElectrodeMenu(containerId, inv, be.getBlockPos());
    }

    public static AbstractContainerMenu createDeflectorMenu(int containerId, Inventory inv, ArcDeflectorBlockEntity be) {
        return new ArcDeflectorMenu(containerId, inv, be.getBlockPos());
    }

    private static <T extends Block> RegistryObject<T> registerBlock(String name, Supplier<T> factory) {
        RegistryObject<T> block = BLOCKS.register(name, factory);
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static BlockBehaviour.Properties metalProps(float destroyTime, float explosionResistance) {
        return BlockBehaviour.Properties.of()
                .strength(destroyTime, explosionResistance)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops();
    }

    private static BlockBehaviour.Properties crystalProps(float destroyTime, float explosionResistance) {
        return BlockBehaviour.Properties.of()
                .strength(destroyTime, explosionResistance)
                .sound(SoundType.AMETHYST)
                .requiresCorrectToolForDrops();
    }
}
