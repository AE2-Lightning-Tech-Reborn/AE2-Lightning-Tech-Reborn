package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.DynamicOps;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.grid.WirelessFrequency;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

/**
 * Shared phase banks. A bank belongs to an overload frequency when its workstation's grid has one,
 * otherwise to the workstation itself. A bank under a player's own id only holds personal settings
 * and whatever that player stored before banks moved to workstations.
 */
public final class PhaseStorage extends SavedData {
    public static final int CAPACITY = 128;
    private static final Logger LOG = LogUtils.getLogger();
    private static final long FREQUENCY_BANKS = 0x4145324C54465251L;
    final Map<UUID, Bank> banks = new LinkedHashMap<>();
    /** Bank records that could not be read. They are written back as they were. */
    final Map<String, Tag> unreadable = new LinkedHashMap<>();

    public static final class Bank {
        String ownerName;
        int frequency;
        final List<ItemStack> originals = new ArrayList<>();
        private int[] positions = new int[0];
        // Keep raw records for missing optional mods until the registry can decode them again.
        final List<CompoundTag> unavailable = new ArrayList<>();
        final Map<UUID, PhaseProfile> profiles = new LinkedHashMap<>();
        final Map<String, Tag> unreadableProfiles = new LinkedHashMap<>();
        long revision;

        Bank(String name, int frequency) {
            ownerName = name;
            this.frequency = frequency;
        }

        /** The frequency that decides who may use this bank, or null for a workstation or personal bank. */
        @Nullable
        public WirelessFrequency frequency(MinecraftServer server) {
            var manager = frequency > 0 ? WirelessFrequencyManager.get(server) : null;
            return manager == null ? null : manager.getFrequency(frequency);
        }

        public PhaseProfile profile(ServerPlayer player) {
            return profiles.computeIfAbsent(player.getUUID(), id -> new PhaseProfile());
        }

        int slotCount() {
            return Math.max(CAPACITY, originals.size() + unavailable.size());
        }

        int position(int index) {
            return positions.length == originals.size() ? positions[index] : index;
        }

        void replaceSlots(List<ItemStack> slots) {
            originals.clear();
            int limit = slots.size() - unavailable.size();
            positions = java.util.stream.IntStream.range(0, limit).filter(index -> !slots.get(index).isEmpty()).toArray();
            for (int index : positions) originals.add(slots.get(index).copy());
            if (slots.size() > CAPACITY) positions = new int[0];
        }

        List<ItemStack> slots() {
            var slots = new ArrayList<ItemStack>(java.util.Collections.nCopies(slotCount(), ItemStack.EMPTY));
            for (int index = 0; index < originals.size(); index++) slots.set(position(index), originals.get(index));
            return slots;
        }

        void adopt(Bank source) {
            var slots = slots();
            for (var item : source.originals) slots.set(slots.indexOf(ItemStack.EMPTY), item);
            replaceSlots(slots);
            source.originals.clear();
            source.positions = new int[0];
        }

        private void loadPositions(int[] saved) {
            if (saved.length != originals.size()) return;
            int previous = -1;
            for (int slot : saved) {
                if (slot <= previous || slot >= slotCount() - unavailable.size()) return;
                previous = slot;
            }
            positions = saved;
        }

        int allowance(ItemStack stack) {
            if (!accepts(stack) || slotCount() > CAPACITY) return 0;
            int count = originals.stream().filter(original -> original.is(stack.getItem())).mapToInt(ItemStack::getCount).sum();
            return Math.max(0, PhaseProjection.bankLimit(stack) - count);
        }

        boolean canDeposit(ItemStack stack) {
            return allowance(stack) > 0 && (originals.size() + unavailable.size() < CAPACITY || originals.stream()
                    .anyMatch(item -> ItemStack.isSameItemSameComponents(item, stack) && item.getCount() < stack.getMaxStackSize()));
        }

        boolean canAdopt(List<ItemStack> incoming) {
            if (originals.size() + unavailable.size() + incoming.size() > CAPACITY) return false;
            var counts = new java.util.HashMap<net.minecraft.world.item.Item, Integer>();
            for (var item : originals) counts.merge(item.getItem(), item.getCount(), Integer::sum);
            for (var item : incoming) {
                if (!accepts(item) || counts.merge(item.getItem(), item.getCount(), Integer::sum) > PhaseProjection.bankLimit(item)) return false;
            }
            return true;
        }

        boolean deposit(ItemStack stack) {
            if (!canDeposit(stack)) return false;
            var cells = slots();
            if (ModuleInventory.store(cells, stack, 0, cells.size() - unavailable.size(), true, 1, stack.getMaxStackSize()) == 0) return false;
            stack.shrink(1);
            replaceSlots(cells);
            revision++;
            return true;
        }

        boolean withdraw(ServerPlayer player, int index) {
            if (index < 0 || index >= originals.size()) return false;
            var original = originals.get(index);
            var inventory = player.getInventory();
            int space = 0;
            for (var item : inventory.getNonEquipmentItems()) {
                if (item.isEmpty() || ItemStack.isSameItemSameComponents(item, original)) {
                    space += Math.max(0, original.getMaxStackSize() - item.getCount());
                }
            }
            if (space < original.getCount()) return false;
            var copy = original.copy();
            if (!inventory.add(copy)) return false;
            var cells = slots();
            cells.set(position(index), copy.isEmpty() ? ItemStack.EMPTY : copy);
            replaceSlots(cells);
            revision++;
            return true;
        }
    }

    public static boolean accepts(ItemStack stack) {
        return !stack.isEmpty() && !stack.is(ModItems.MODULE_PHASE) && (ModuleInventory.managed(stack)
                || stack.getItem() instanceof OverloadDeviceModuleItem
                || stack.is(ModItems.MODULE_TRIDENT_FORM) || stack.is(ModItems.MODULE_MACE_FORM)
                || stack.is(ModItems.MODULE_RAILGUN_FORM) || stack.is(ModItems.MODULE_CONSTANT_MINING));
    }

    private static final SavedDataType<PhaseStorage> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("ae2lt", "phases"),
            level -> new PhaseStorage(),
            level -> CompoundTag.CODEC.xmap(
                    tag -> PhaseStorage.load(tag, level.registryAccess()),
                    data -> data.save(new CompoundTag(), level.registryAccess())));

    public static PhaseStorage get(ServerPlayer player) {
        return get(player.level().getServer());
    }

    public static PhaseStorage get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public static UUID frequencyBank(int frequency) {
        return new UUID(FREQUENCY_BANKS, frequency);
    }

    public Bank bank(UUID id, String name, int frequency) {
        Bank bank = banks.computeIfAbsent(id, key -> new Bank(name, frequency));
        if (!bank.ownerName.equals(name) || bank.frequency != frequency) {
            bank.ownerName = name;
            bank.frequency = frequency;
            setDirty();
        }
        return bank;
    }

    /** The bank this workstation opens: its grid's overload frequency, or else its own. */
    public UUID station(OverloadDeviceWorkbenchBlockEntity station) {
        int frequency = station.phaseFrequency();
        var manager = frequency > 0 && station.getLevel() != null
                ? WirelessFrequencyManager.get(station.getLevel().getServer()) : null;
        var shared = manager == null ? null : manager.getFrequency(frequency);
        if (shared != null) {
            UUID id = frequencyBank(frequency);
            bank(id, shared.getName(), frequency);
            return id;
        }
        UUID id = station.phaseBank();
        bank(id, station.getBlockPos().toShortString(), 0);
        return id;
    }

    /** Whether this workstation's bank already holds originals, without creating the bank. */
    public boolean stocked(OverloadDeviceWorkbenchBlockEntity station) {
        int frequency = station.phaseFrequency();
        var bank = banks.get(frequency > 0 ? frequencyBank(frequency) : station.phaseBankOrNull());
        return bank != null && !(bank.originals.isEmpty() && bank.unavailable.isEmpty());
    }

    public Bank own(ServerPlayer player) {
        return bank(player.getUUID(), player.getScoreboardName(), 0);
    }

    public Bank access(ServerPlayer player, UUID id) {
        return access(player, id, false);
    }

    /** @param linked the caller found this id on gear the player is using */
    public Bank access(ServerPlayer player, UUID id, boolean linked) {
        if (player.getUUID().equals(id)) return own(player);
        Bank bank = banks.get(id);
        if (bank == null) return null;
        var shared = bank.frequency(player.level().getServer());
        if (shared != null) return shared.getPlayerAccess(player).canUse() ? bank : null;
        // A workstation bank follows the gear that was attached at that workstation.
        if (!linked) {
            for (var stack : Gear.equipped(player).values()) {
                if (id.equals(stack.get(ModDataComponents.PHASE_OWNER))) return bank;
            }
            return null;
        }
        return bank;
    }

    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        var all = new CompoundTag();
        for (var entry : banks.entrySet()) {
            Bank bank = entry.getValue();
            var data = new CompoundTag();
            data.putString("owner", bank.ownerName);
            if (bank.frequency > 0) data.putInt("frequency", bank.frequency);
            var originals = new ListTag();
            for (var stack : bank.originals) {
                ItemStack.CODEC.encodeStart(ops, stack)
                        .resultOrPartial(error -> LOG.error("Phase original {} was not saved: {}", stack, error))
                        .ifPresent(originals::add);
            }
            originals.addAll(bank.unavailable);
            data.put("originals", originals);
            if (bank.positions.length == bank.originals.size()) data.putIntArray("original_slots", bank.positions);
            var profiles = new CompoundTag();
            for (var profile : bank.profiles.entrySet()) {
                String key = profile.getKey().toString();
                PhaseProfile.CODEC.encodeStart(ops, profile.getValue())
                        .resultOrPartial(error -> LOG.error("Phase profile {} was not saved: {}", key, error))
                        .ifPresent(encoded -> profiles.put(key, encoded));
            }
            data.put("profiles", profiles);
            if (!bank.unreadableProfiles.isEmpty()) data.put("unreadable_profiles", map(bank.unreadableProfiles));
            all.put(entry.getKey().toString(), data);
        }
        tag.put("banks", all);
        if (!unreadable.isEmpty()) tag.put("unreadable", map(unreadable));
        return tag;
    }

    private static CompoundTag map(Map<String, Tag> entries) {
        var result = new CompoundTag();
        entries.forEach((key, value) -> result.put(key, value.copy()));
        return result;
    }

    // One bad record must not take the rest down: vanilla replaces a SavedData that fails to load with an empty one.
    static PhaseStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        var result = new PhaseStorage();
        for (String section : List.of("banks", "unreadable")) {
            var records = tag.getCompoundOrEmpty(section);
            for (String key : records.keySet()) {
                var raw = records.get(key);
                if (!result.read(key, raw, ops)) {
                    LOG.error("Phase bank {} could not be read and is kept as raw data", key);
                    if (raw != null) result.unreadable.put(key, raw.copy());
                }
            }
        }
        return result;
    }

    private boolean read(String key, Tag raw, DynamicOps<Tag> ops) {
        try {
            UUID id = UUID.fromString(key);
            if (!(raw instanceof CompoundTag data) || banks.containsKey(id)
                    || data.getString("owner").isEmpty()) return false;
            var bank = new Bank(data.getStringOr("owner", ""), data.getIntOr("frequency", 0));
            for (Tag entry : data.getListOrEmpty("originals")) {
                if (!(entry instanceof CompoundTag)) continue;
                var stack = ItemStack.CODEC.parse(ops, entry).result();
                if (stack.isPresent()) bank.originals.add(stack.get());
                else bank.unavailable.add((CompoundTag) entry.copy());
            }
            bank.loadPositions(data.getIntArray("original_slots").orElseGet(() -> new int[0]));
            for (String section : List.of("profiles", "unreadable_profiles")) {
                var profiles = data.getCompoundOrEmpty(section);
                for (String player : profiles.keySet()) {
                    var profile = profile(player, profiles.get(player), ops);
                    if (profile != null && !bank.profiles.containsKey(UUID.fromString(player))) {
                        bank.profiles.put(UUID.fromString(player), profile);
                    } else {
                        LOG.error("Phase profile {} in bank {} could not be read and is kept as raw data", player, key);
                        var rawProfile = profiles.get(player);
                        if (rawProfile != null) bank.unreadableProfiles.put(player, rawProfile.copy());
                    }
                }
            }
            banks.put(id, bank);
            return true;
        } catch (RuntimeException e) {
            LOG.error("Phase bank {} failed to load", key, e);
            return false;
        }
    }

    @Nullable
    private static PhaseProfile profile(String player, Tag raw, DynamicOps<Tag> ops) {
        try {
            UUID.fromString(player);
            return PhaseProfile.CODEC.parse(ops, raw).result().orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
