package com.moakiee.ae2lt.registry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.Codec;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraftforge.registries.ForgeRegistries;

import com.moakiee.ae2lt.celestweave.phase.PhaseLockEnergySnapshot;
import com.moakiee.ae2lt.celestweave.phase.PhaseLockProjectionLink;
import com.moakiee.ae2lt.celestweave.state.CelestweaveModuleContainer;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.tiangong.MagnetFilters;
import com.moakiee.ae2lt.tiangong.TiangongModuleEntries;
import com.moakiee.ae2lt.tiangong.ToolSettings;
import com.moakiee.ae2lt.util.ItemStackTagSupport;

/** Typed access to namespaced ItemStack NBT, persisted and synchronized with the stack. */
public final class ModDataComponents {
    private ModDataComponents() {
    }

    /** NBT key 统一前缀：所有 AE2LT 私有数据都放在这里，便于投影镜像等逻辑过滤。 */
    public static final String TAG_PREFIX = "ae2lt:";

    /** NBT key with typed read, write and remove operations. */
    public static final class ComponentKey<T> {
        private final String nbtKey;
        private final Function<CompoundTag, T> decode;
        private final BiConsumer<CompoundTag, T> encode;

        private ComponentKey(String nbtKey, Function<CompoundTag, T> decode, BiConsumer<CompoundTag, T> encode) {
            this.nbtKey = nbtKey;
            this.decode = decode;
            this.encode = encode;
        }

        public String nbtKey() {
            return nbtKey;
        }

        /** 读：key 缺失或 tag 为空时返回 null（对齐 1.21 的 {@code stack.get(DataComponentType)}）。 */
        @Nullable
        public T get(ItemStack stack) {
            CompoundTag tag = stack.getTag();
            if (tag == null || !tag.contains(nbtKey)) {
                return null;
            }
            T value = decode.apply(tag);
            if (value instanceof CelestweaveModuleContainer
                    && CelestweaveModuleContainer.needsMigration(tag.getCompound(nbtKey))) {
                var migrated = tag.copy();
                encode.accept(migrated, value);
                stack.setTag(migrated);
            }
            return value;
        }

        /** 读：key 缺失时返回 def。 */
        public T getOrDefault(ItemStack stack, T def) {
            T value = get(stack);
            return value != null ? value : def;
        }

        /** 写：内部 encode 自行决定"空值即删除"的语义。 */
        public void set(ItemStack stack, T value) {
            if (stack == null || stack.isEmpty()) {
                return;
            }
            ItemStackTagSupport.updateTag(stack, tag -> encode.accept(tag, value));
        }

        /** 删：移除该 NBT key（tag 变空时 ItemStackTagSupport 会置 null）。 */
        public void remove(ItemStack stack) {
            if (stack == null || stack.isEmpty()) {
                return;
            }
            ItemStackTagSupport.updateTag(stack, tag -> tag.remove(nbtKey));
        }

        public boolean has(ItemStack stack) {
            CompoundTag tag = stack.getTag();
            return tag != null && tag.contains(nbtKey);
        }
    }

    /** Per-stack railgun module entries（手动 NBT：1.20.1 无 ItemStack Codec/StreamCodec）。 */
    public static final ComponentKey<RailgunModuleEntries> RAILGUN_MODULE_ENTRIES = new ComponentKey<>(
            TAG_PREFIX + "railgun_module_entries",
            tag -> RailgunModuleEntries.load(tag.getCompound(TAG_PREFIX + "railgun_module_entries")),
            (tag, v) -> tag.put(TAG_PREFIX + "railgun_module_entries", v.save()));

    /** Persistent UI toggles for the railgun (terrain destruction, PVP) —— Codec + NbtOps 编解码。 */
    public static final ComponentKey<RailgunSettings> RAILGUN_SETTINGS = codecKey(
            TAG_PREFIX + "railgun_settings", RailgunSettings.CODEC, RailgunSettings.DEFAULT);

    /** Structural core installed in an electromagnetic railgun（空栈即删除）。 */
    public static final ComponentKey<ItemStack> RAILGUN_STRUCTURAL_CORE = itemStackKey(
            TAG_PREFIX + "railgun_structural_core");

    /** Server-authoritative charge ticks while the player is holding right-click. */
    public static final ComponentKey<Long> RAILGUN_CHARGE_TICKS = longKey(TAG_PREFIX + "railgun_charge_ticks");

    /** Per-stack FE energy buffer for v4 overload-device railguns. */
    public static final ComponentKey<Long> RAILGUN_ENERGY_BUFFER = longKey(TAG_PREFIX + "railgun_energy_buffer");

    /** Structural core installed in one Celestweave armor piece（空栈即删除）。 */
    public static final ComponentKey<ItemStack> CELESTWEAVE_STRUCTURAL_CORE = itemStackKey(
            TAG_PREFIX + "celestweave_structural_core");

    /** Per-stack FE energy buffer for v4 Celestweave armor pieces. */
    public static final ComponentKey<Long> CELESTWEAVE_ENERGY_BUFFER = longKey(TAG_PREFIX + "celestweave_energy_buffer");

    /** Installed modules, toggles and per-submodule data for one Celestweave armor piece（手动 NBT）。 */
    public static final ComponentKey<CelestweaveModuleContainer> CELESTWEAVE_MODULES = new ComponentKey<>(
            TAG_PREFIX + "celestweave_modules",
            tag -> CelestweaveModuleContainer.load(tag.getCompound(TAG_PREFIX + "celestweave_modules")),
            (tag, v) -> tag.put(TAG_PREFIX + "celestweave_modules", v.save()));

    /**
     * Server-authoritative "modules are powered this tick" flag. Absent means powered (the common
     * case)；只有断电的装备才写 {@code false}。
     */
    public static final ComponentKey<Boolean> CELESTWEAVE_MODULES_POWERED = boolKey(
            TAG_PREFIX + "celestweave_modules_powered");

    /** UUID and monotonic mirror version carried only by a phase-lock projection（可空）。 */
    public static final ComponentKey<PhaseLockProjectionLink> PHASE_LOCK_PROJECTION_LINK = codecKey(
            TAG_PREFIX + "phase_lock_projection_link", PhaseLockProjectionLink.CODEC, null);

    /** Server-authored HUD values, excluded from the writable projection mirror. */
    public static final ComponentKey<PhaseLockEnergySnapshot> PHASE_LOCK_ENERGY_SNAPSHOT = codecKey(
            TAG_PREFIX + "phase_lock_energy_snapshot", PhaseLockEnergySnapshot.CODEC, null);

    /** Monotonic mirror version carried only by authoritative phase-locked armor. */
    public static final ComponentKey<Long> PHASE_LOCK_ARMOR_UPDATE = longKey(TAG_PREFIX + "phase_lock_armor_update");

    // ---- 天工与相位系统组件 ----

    public static final ComponentKey<com.moakiee.ae2lt.tiangong.HandheldSetup> HANDHELD_SETUP = codecKey(
            TAG_PREFIX + "handheld_setup", com.moakiee.ae2lt.tiangong.HandheldSetup.CODEC, null);
    public static final ComponentKey<ToolSettings> TIANGONG = codecKey(
            TAG_PREFIX + "tiangong", ToolSettings.CODEC, ToolSettings.DEFAULT);

    public static final ComponentKey<TiangongModuleEntries> TIANGONG_MODULES = new ComponentKey<>(
            TAG_PREFIX + "tiangong_modules",
            tag -> TiangongModuleEntries.load(tag.getCompound(TAG_PREFIX + "tiangong_modules")),
            (tag, v) -> {
                if (v == null || v.entries().isEmpty()) {
                    tag.remove(TAG_PREFIX + "tiangong_modules");
                } else {
                    tag.put(TAG_PREFIX + "tiangong_modules", v.save());
                }
            });

    public static final ComponentKey<UUID> PHASE_OWNER = uuidKey(TAG_PREFIX + "phase_owner");

    public static final ComponentKey<List<ItemStack>> MODULE_CONTENTS = itemListKey(TAG_PREFIX + "module_contents");

    public static final ComponentKey<ItemStack> EQUIPPED_ENCHANTMENT_MODULE = itemStackKey(
            TAG_PREFIX + "equipped_enchantment_module");

    public static final ComponentKey<ItemStack> EQUIPPED_MYTHIC_MODULE = itemStackKey(
            TAG_PREFIX + "equipped_mythic_module");

    public static final ComponentKey<Map<Enchantment, Integer>> LOCAL_ENCHANTMENTS = enchantmentMapKey(
            TAG_PREFIX + "local_enchantments");

    public static final ComponentKey<Map<Enchantment, Integer>> SEALED_ENCHANTMENTS = enchantmentMapKey(
            TAG_PREFIX + "sealed_enchantments");

    public static final ComponentKey<CompoundTag> SEALED_MYTHIC = compoundKey(TAG_PREFIX + "sealed_mythic");

    public static final ComponentKey<Map<Enchantment, Integer>> PHASE_ENCHANTMENTS = enchantmentMapKey(
            TAG_PREFIX + "phase_enchantments");

    public static final ComponentKey<CelestweaveModuleContainer> PHASE_ARMOR = new ComponentKey<>(
            TAG_PREFIX + "phase_armor",
            tag -> CelestweaveModuleContainer.load(tag.getCompound(TAG_PREFIX + "phase_armor")),
            (tag, v) -> tag.put(TAG_PREFIX + "phase_armor", v.save()));

    public static final ComponentKey<RailgunModuleEntries> PHASE_GUN = new ComponentKey<>(
            TAG_PREFIX + "phase_gun",
            tag -> RailgunModuleEntries.load(tag.getCompound(TAG_PREFIX + "phase_gun")),
            (tag, v) -> tag.put(TAG_PREFIX + "phase_gun", v.save()));

    public static final ComponentKey<CompoundTag> MYTHIC_PLAN = compoundKey(TAG_PREFIX + "mythic_plan");

    public static final ComponentKey<CompoundTag> PHASE_SUMMARY = compoundKey(TAG_PREFIX + "phase_summary");

    public static final ComponentKey<Integer> MYTHIC_LEVEL = intKey(TAG_PREFIX + "mythic_level");

    public static final ComponentKey<Boolean> FIRMAMENT_ASCENDED = boolKey(TAG_PREFIX + "firmament_ascended");

    public static final ComponentKey<MagnetFilters> MAGNET_FILTERS = codecKey(
            TAG_PREFIX + "magnet_filters", MagnetFilters.CODEC, MagnetFilters.DEFAULT);

    public static final ComponentKey<Integer> MYTHIC_SOCKET_BASE = intKey(TAG_PREFIX + "mythic_socket_base");

    public static final ComponentKey<Integer> MYTHIC_SOCKET_MODIFIER = intKey(TAG_PREFIX + "mythic_socket_modifier");

    // ---- 组件构造助手 ----

    /** Codec 组件：NbtOps 编解码（仅用于纯数据 record，不依赖 registry 上下文）。 */
    private static <T> ComponentKey<T> codecKey(String key, Codec<T> codec, T def) {
        return new ComponentKey<>(
                key,
                tag -> codec.parse(NbtOps.INSTANCE, tag.get(key)).result().orElse(def),
                (tag, v) -> codec.encodeStart(NbtOps.INSTANCE, v).result().ifPresent(t -> tag.put(key, t)));
    }

    private static ComponentKey<Long> longKey(String key) {
        return new ComponentKey<>(key, tag -> tag.getLong(key), (tag, v) -> tag.putLong(key, v));
    }

    private static ComponentKey<Boolean> boolKey(String key) {
        return new ComponentKey<>(key, tag -> tag.getBoolean(key), (tag, v) -> tag.putBoolean(key, v));
    }

    private static ComponentKey<Integer> intKey(String key) {
        return new ComponentKey<>(key, tag -> tag.getInt(key), (tag, v) -> tag.putInt(key, v));
    }

    private static ComponentKey<UUID> uuidKey(String key) {
        return new ComponentKey<>(
                key,
                tag -> tag.hasUUID(key) ? tag.getUUID(key) : null,
                (tag, v) -> {
                    if (v == null) tag.remove(key);
                    else tag.putUUID(key, v);
                });
    }

    private static ComponentKey<CompoundTag> compoundKey(String key) {
        return new ComponentKey<>(
                key,
                tag -> tag.getCompound(key).copy(),
                (tag, v) -> {
                    if (v == null || v.isEmpty()) tag.remove(key);
                    else tag.put(key, v.copy());
                });
    }

    private static ComponentKey<List<ItemStack>> itemListKey(String key) {
        return new ComponentKey<>(
                key,
                tag -> {
                    var list = tag.getList(key, Tag.TAG_COMPOUND);
                    var items = new ArrayList<ItemStack>(list.size());
                    for (int i = 0; i < list.size(); i++) {
                        var entry = list.getCompound(i);
                        items.add(entry.isEmpty() ? ItemStack.EMPTY : ItemStack.of(entry));
                    }
                    return List.copyOf(items);
                },
                (tag, v) -> {
                    if (v == null) {
                        tag.remove(key);
                        return;
                    }
                    int last = v.size() - 1;
                    while (last >= 0 && v.get(last).isEmpty()) {
                        last--;
                    }
                    if (last < 0) {
                        tag.remove(key);
                        return;
                    }
                    var list = new ListTag();
                    for (int i = 0; i <= last; i++) {
                        var stack = v.get(i);
                        list.add(stack.isEmpty() ? new CompoundTag() : stack.save(new CompoundTag()));
                    }
                    tag.put(key, list);
                });
    }

    private static ComponentKey<Map<Enchantment, Integer>> enchantmentMapKey(String key) {
        return new ComponentKey<>(
                key,
                tag -> {
                    var mapTag = tag.getCompound(key);
                    var result = new LinkedHashMap<Enchantment, Integer>();
                    for (String id : mapTag.getAllKeys()) {
                        var loc = ResourceLocation.tryParse(id);
                        var enchant = loc == null ? null : ForgeRegistries.ENCHANTMENTS.getValue(loc);
                        int lvl = mapTag.getInt(id);
                        if (enchant != null && lvl > 0) {
                            result.put(enchant, lvl);
                        }
                    }
                    return Map.copyOf(result);
                },
                (tag, v) -> {
                    if (v == null) {
                        tag.remove(key);
                        return;
                    }
                    var mapTag = new CompoundTag();
                    for (var entry : v.entrySet()) {
                        var loc = ForgeRegistries.ENCHANTMENTS.getKey(entry.getKey());
                        if (loc != null && entry.getValue() != null && entry.getValue() > 0) {
                            mapTag.putInt(loc.toString(), entry.getValue());
                        }
                    }
                    tag.put(key, mapTag);
                });
    }

    /**
     * ItemStack 值组件：1.20.1 的 {@code ItemStack.save(CompoundTag)} / {@code ItemStack.of(CompoundTag)}
     * 不需要 HolderLookup.Provider，可直接做 NBT 往返；空栈视为"无"并删除 key。
     */
    private static ComponentKey<ItemStack> itemStackKey(String key) {
        return new ComponentKey<>(
                key,
                tag -> {
                    ItemStack stack = ItemStack.of(tag.getCompound(key));
                    return stack.isEmpty() ? ItemStack.EMPTY : stack;
                },
                (tag, v) -> {
                    if (v == null || v.isEmpty()) {
                        tag.remove(key);
                    } else {
                        tag.put(key, v.save(new CompoundTag()));
                    }
                });
    }
}
