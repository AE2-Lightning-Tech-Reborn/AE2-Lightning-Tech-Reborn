package com.moakiee.ae2lt.registry;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.phase.PhaseLockEnergySnapshot;
import com.moakiee.ae2lt.celestweave.phase.PhaseLockProjectionLink;
import com.moakiee.ae2lt.celestweave.state.CelestweaveModuleContainer;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.tiangong.MagnetFilters;
import com.moakiee.ae2lt.tiangong.HandheldSetup;
import com.moakiee.ae2lt.tiangong.MythicSigils;
import com.moakiee.ae2lt.tiangong.TiangongModuleEntries;
import com.moakiee.ae2lt.tiangong.ToolSettings;
import com.moakiee.thunderbolt.core.storage.cell.IndexedCellSummary;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Custom DataComponent types used by AE2LT. Currently focused on carrying
 * machine-specific memory-card configuration that AE2's generic memory-card
 * export (IUpgradeable/IConfigurableObject/IPriorityHost/IConfigInvHost)
 * does not cover — e.g. per-face output toggles, auto-export flags, interface
 * mode switches, etc.
 */
public final class ModDataComponents {
    private ModDataComponents() {}

    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, AE2LightningTech.MODID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> VACUUM_BUFFER =
            DATA_COMPONENTS.registerComponentType("vacuum_buffer", builder -> builder
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> SMART_FILTER =
            DATA_COMPONENTS.registerComponentType("smart_filter", builder -> builder
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ToolSettings>> TIANGONG =
            DATA_COMPONENTS.registerComponentType("tiangong", builder -> builder
                    .persistent(ToolSettings.CODEC).networkSynchronized(ByteBufCodecs.fromCodec(ToolSettings.CODEC)));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<HandheldSetup>> HANDHELD_SETUP =
            DATA_COMPONENTS.registerComponentType("handheld_setup", builder -> builder
                    .persistent(HandheldSetup.CODEC).networkSynchronized(ByteBufCodecs.fromCodec(HandheldSetup.CODEC)));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TiangongModuleEntries>>
            TIANGONG_MODULES = DATA_COMPONENTS.registerComponentType("tiangong_modules", builder -> builder
                    .persistent(TiangongModuleEntries.CODEC)
                    .networkSynchronized(TiangongModuleEntries.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> SUPPLY_ID =
            DATA_COMPONENTS.registerComponentType("supply_id", builder -> builder
                    .persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> SUPPLY_RULES =
            DATA_COMPONENTS.registerComponentType("supply_rules", builder -> builder
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> PHASE_OWNER =
            DATA_COMPONENTS.registerComponentType("phase_owner", builder -> builder
                    .persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> MODULE_CONTENTS =
            DATA_COMPONENTS.registerComponentType("module_contents", builder -> builder
                    .persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemStack>> EQUIPPED_ENCHANTMENT_MODULE =
            DATA_COMPONENTS.registerComponentType("equipped_enchantment_module", builder -> builder
                    .persistent(ItemStack.CODEC).networkSynchronized(ItemStack.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemStack>> EQUIPPED_MYTHIC_MODULE =
            DATA_COMPONENTS.registerComponentType("equipped_mythic_module", builder -> builder
                    .persistent(ItemStack.CODEC).networkSynchronized(ItemStack.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemEnchantments>> LOCAL_ENCHANTMENTS =
            DATA_COMPONENTS.registerComponentType("local_enchantments", builder -> builder
                    .persistent(ItemEnchantments.CODEC).networkSynchronized(ItemEnchantments.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemEnchantments>> SEALED_ENCHANTMENTS =
            DATA_COMPONENTS.registerComponentType("sealed_enchantments", builder -> builder
                    .persistent(ItemEnchantments.CODEC).networkSynchronized(ItemEnchantments.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DataComponentPatch>> SEALED_MYTHIC =
            DATA_COMPONENTS.registerComponentType("sealed_mythic", builder -> builder
                    .persistent(DataComponentPatch.CODEC).networkSynchronized(DataComponentPatch.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemEnchantments>> PHASE_ENCHANTMENTS =
            DATA_COMPONENTS.registerComponentType("phase_enchantments", builder -> builder
                    .networkSynchronized(ItemEnchantments.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CelestweaveModuleContainer>> PHASE_ARMOR =
            DATA_COMPONENTS.registerComponentType("phase_armor", builder -> builder
                    .networkSynchronized(CelestweaveModuleContainer.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RailgunModuleEntries>> PHASE_GUN =
            DATA_COMPONENTS.registerComponentType("phase_gun", builder -> builder
                    .networkSynchronized(RailgunModuleEntries.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> MYTHIC_PLAN =
            DATA_COMPONENTS.registerComponentType("mythic_plan", builder -> builder
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> PHASE_SUMMARY =
            DATA_COMPONENTS.registerComponentType("phase_summary", builder -> builder.networkSynchronized(CustomData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MYTHIC_LEVEL =
            DATA_COMPONENTS.registerComponentType("mythic_level", builder -> builder.persistent(Codec.intRange(0, 4))
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> FIRMAMENT_ASCENDED =
            DATA_COMPONENTS.registerComponentType("firmament_ascended", builder -> builder.persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<MythicSigils>> MYTHIC_SIGILS =
            DATA_COMPONENTS.registerComponentType("mythic_sigils", builder -> builder.persistent(MythicSigils.CODEC)
                    .networkSynchronized(StreamCodec.composite(
                            ByteBufCodecs.BOOL, MythicSigils::supremacy,
                            ByteBufCodecs.VAR_INT, MythicSigils::malice,
                            MythicSigils::new)));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MYTHIC_SOCKET_BASE =
            DATA_COMPONENTS.registerComponentType("mythic_socket_base", builder -> builder
                    .persistent(Codec.intRange(0, 4)).networkSynchronized(ByteBufCodecs.VAR_INT));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MYTHIC_SOCKET_MODIFIER =
            DATA_COMPONENTS.registerComponentType("mythic_socket_modifier", builder -> builder
                    .persistent(Codec.intRange(-4, 1)).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** Display summary only; the cell UUID and world inventory retain their existing storage. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<IndexedCellSummary>>
            INFINITE_CELL_SUMMARY = DATA_COMPONENTS.registerComponentType("infinite_cell_summary", builder -> builder
                    .persistent(RecordCodecBuilder.create(i -> i.group(
                            Codec.intRange(0, Integer.MAX_VALUE).fieldOf("types")
                                    .forGetter(IndexedCellSummary::totalTypes),
                            Codec.LONG.fieldOf("bytes")
                                    .forGetter(IndexedCellSummary::usedBytes)
                    ).apply(i, IndexedCellSummary::new)))
                    .networkSynchronized(StreamCodec.composite(
                            ByteBufCodecs.VAR_INT, IndexedCellSummary::totalTypes,
                            ByteBufCodecs.VAR_LONG, IndexedCellSummary::usedBytes,
                            IndexedCellSummary::new)));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>>
            IO_PORT_PENDING = DATA_COMPONENTS.registerComponentType("io_port_pending", builder -> builder
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC));

    /** Owned resources on a dismantled interface; deliberately excluded from memory cards. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>>
            INTERFACE_INPUT_BUFFER = DATA_COMPONENTS.registerComponentType(
                    "interface_input_buffer", builder -> builder
                            .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC));

    /** The wireless terminal owns manual inputs just as it owns its ordinary crafting grid. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>>
            TIANSHU_WORKSTATIONS = DATA_COMPONENTS.registerComponentType(
                    "tianshu_workstations", builder -> builder
                            .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC));

    /** MEST's native encoder and the Tianshu encoder each own their physical output and draft. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>>
            MEST_TIANSHU_PATTERN = DATA_COMPONENTS.registerComponentType(
                    "mest_tianshu_pattern", builder -> builder
                            .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC));

    /**
     * A machine-specific configuration blob written by a block entity's
     * {@code exportSettings(MEMORY_CARD, ...)} and read back by
     * {@code importSettings(MEMORY_CARD, ...)}.
     *
     * The schema of the inner CompoundTag is owned by each BE — there's no
     * cross-machine compatibility guarantee. Same-block copy/paste is the
     * only use case we care about.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>>
            EXPORTED_MACHINE_CONFIG = DATA_COMPONENTS.registerComponentType(
                    "exported_machine_config",
                    builder -> builder
                            .persistent(CustomData.CODEC)
                            .networkSynchronized(CustomData.STREAM_CODEC));

    /** Per-stack railgun module entries. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RailgunModuleEntries>>
            RAILGUN_MODULE_ENTRIES = DATA_COMPONENTS.registerComponentType(
                    "railgun_module_entries",
                    builder -> builder
                            .persistent(RailgunModuleEntries.CODEC)
                            .networkSynchronized(RailgunModuleEntries.STREAM_CODEC));

    /** Structural core installed in an electromagnetic railgun. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemStackTemplate>>
            RAILGUN_STRUCTURAL_CORE = DATA_COMPONENTS.registerComponentType(
                    "railgun_structural_core",
                    builder -> builder
                            .persistent(ItemStackTemplate.CODEC)
                            .networkSynchronized(ItemStackTemplate.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<MagnetFilters>> MAGNET_FILTERS =
            DATA_COMPONENTS.registerComponentType("magnet_filters", builder -> builder
                    .persistent(MagnetFilters.CODEC).networkSynchronized(ByteBufCodecs.fromCodec(MagnetFilters.CODEC)));

    /** Persistent UI toggles for the railgun (terrain destruction, PVP). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RailgunSettings>>
            RAILGUN_SETTINGS = DATA_COMPONENTS.registerComponentType(
                    "railgun_settings",
                    builder -> builder
                            .persistent(RailgunSettings.CODEC)
                            .networkSynchronized(RailgunSettings.STREAM_CODEC));

    /** Server-authoritative charge ticks while the player is holding right-click. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>>
            RAILGUN_CHARGE_TICKS = DATA_COMPONENTS.registerComponentType(
                    "railgun_charge_ticks",
                    builder -> builder
                            .persistent(Codec.LONG)
                            .networkSynchronized(ByteBufCodecs.VAR_LONG));

    /** Per-stack FE energy buffer for v4 overload-device railguns. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>>
            RAILGUN_ENERGY_BUFFER = DATA_COMPONENTS.registerComponentType(
                    "railgun_energy_buffer",
                    builder -> builder
                            .persistent(Codec.LONG)
                            .networkSynchronized(ByteBufCodecs.VAR_LONG));

    /** Structural core installed in one Celestweave armor piece. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemStackTemplate>>
            CELESTWEAVE_STRUCTURAL_CORE = DATA_COMPONENTS.registerComponentType(
                    "celestweave_structural_core",
                    builder -> builder
                            .persistent(ItemStackTemplate.CODEC)
                            .networkSynchronized(ItemStackTemplate.STREAM_CODEC));

    /** Per-stack FE energy buffer for v4 Celestweave armor pieces. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>>
            CELESTWEAVE_ENERGY_BUFFER = DATA_COMPONENTS.registerComponentType(
                    "celestweave_energy_buffer",
                    builder -> builder
                            .persistent(Codec.LONG)
                            .networkSynchronized(ByteBufCodecs.VAR_LONG));

    /** Installed modules, toggles and per-submodule data for one Celestweave armor piece. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CelestweaveModuleContainer>>
            CELESTWEAVE_MODULES = DATA_COMPONENTS.registerComponentType(
                    "celestweave_modules",
                    builder -> builder
                            .persistent(CelestweaveModuleContainer.CODEC)
                            .networkSynchronized(CelestweaveModuleContainer.STREAM_CODEC)
                            .cacheEncoding());

    /**
     * Server-authoritative "modules are powered this tick" flag. Absent means powered (the common
     * case); only an unpowered piece carries {@code false}. Synced so the client can mirror the
     * server's energy-based forced-off state when deriving submodule activity from the stack.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>>
            CELESTWEAVE_MODULES_POWERED = DATA_COMPONENTS.registerComponentType(
                    "celestweave_modules_powered",
                    builder -> builder
                            .networkSynchronized(ByteBufCodecs.BOOL));

    /** UUID and monotonic mirror version carried only by a phase-lock projection. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PhaseLockProjectionLink>>
            PHASE_LOCK_PROJECTION_LINK = DATA_COMPONENTS.registerComponentType(
                    "phase_lock_projection_link",
                    builder -> builder
                            .persistent(PhaseLockProjectionLink.CODEC)
                            .networkSynchronized(PhaseLockProjectionLink.STREAM_CODEC));

    /** Server-authored HUD values, excluded from the writable projection mirror. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PhaseLockEnergySnapshot>>
            PHASE_LOCK_ENERGY_SNAPSHOT = DATA_COMPONENTS.registerComponentType(
                    "phase_lock_energy_snapshot",
                    builder -> builder.networkSynchronized(PhaseLockEnergySnapshot.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> TESLA_PENDING =
            DATA_COMPONENTS.registerComponentType("tesla_pending", builder -> builder
                    .persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC));

    /** Monotonic mirror version carried only by authoritative phase-locked armor. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>>
            PHASE_LOCK_ARMOR_UPDATE = DATA_COMPONENTS.registerComponentType(
                    "phase_lock_armor_update",
                    builder -> builder
                            .persistent(Codec.LONG)
                            .networkSynchronized(ByteBufCodecs.VAR_LONG));

    /** Bound Arc Discharger coordinates (max 4) carried by the handheld Arc Analyzer. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.moakiee.ae2lt.arc.item.ArcAnalyzerBindings>>
            ARC_ANALYZER_BINDINGS = DATA_COMPONENTS.registerComponentType(
                    "arc_analyzer_bindings",
                    builder -> builder
                            .persistent(com.moakiee.ae2lt.arc.item.ArcAnalyzerBindings.CODEC)
                            .networkSynchronized(com.moakiee.ae2lt.arc.item.ArcAnalyzerBindings.STREAM_CODEC));
}
