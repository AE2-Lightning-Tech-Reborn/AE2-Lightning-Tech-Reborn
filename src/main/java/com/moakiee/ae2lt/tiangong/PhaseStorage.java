package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;

import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.registry.ModItems;

public final class PhaseStorage extends SavedData {
    public static final int CAPACITY = 128;
    private static final Codec<UUID> ID = Codec.STRING.xmap(UUID::fromString, UUID::toString);
    private static final Codec<Bank> BANK = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("owner").forGetter(b -> b.ownerName),
            ItemStack.CODEC.listOf().fieldOf("originals").forGetter(b -> b.originals),
            Codec.unboundedMap(ID, PhaseProfile.CODEC).fieldOf("profiles").forGetter(b -> b.profiles)
    ).apply(i, Bank::new));
    private static final Codec<Map<UUID, Bank>> BANKS = Codec.unboundedMap(ID, BANK);
    final Map<UUID, Bank> banks = new LinkedHashMap<>();

    public static final class Bank {
        String ownerName;
        final List<ItemStack> originals;
        final Map<UUID, PhaseProfile> profiles;
        long revision;

        Bank(String name, List<ItemStack> originals, Map<UUID, PhaseProfile> profiles) {
            ownerName = name;
            this.originals = new ArrayList<>(originals);
            this.profiles = new LinkedHashMap<>(profiles);
        }

        public boolean permits(ServerPlayer player) {
            var team = player.getTeam();
            return team != null && team == player.getScoreboard().getPlayersTeam(ownerName);
        }

        public PhaseProfile profile(ServerPlayer player) {
            return profiles.computeIfAbsent(player.getUUID(), id -> new PhaseProfile());
        }

        boolean deposit(ItemStack stack) {
            if (originals.size() >= CAPACITY || !accepts(stack)) return false;
            if (ModItems.MYTHIC_MODULE != null && stack.is(ModItems.MYTHIC_MODULE)
                    && originals.stream().anyMatch(i -> i.is(ModItems.MYTHIC_MODULE))) return false;
            originals.add(stack.split(1));
            revision++;
            return true;
        }

        boolean withdraw(ServerPlayer player, int index) {
            if (index < 0 || index >= originals.size()) return false;
            var original = originals.get(index);
            if (player.getInventory().getFreeSlot() < 0 && player.getInventory().getSlotWithRemainingSpace(original) < 0) return false;
            if (!player.getInventory().add(original.copy())) return false;
            originals.remove(index);
            revision++;
            return true;
        }
    }

    public static boolean accepts(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.ENCHANTED_BOOK)
                || ModItems.MYTHIC_MODULE != null && MythicIntegration.accepts(stack)
                || stack.getItem() instanceof OverloadDeviceModuleItem
                || stack.is(ModItems.TRIDENT_FORM_MODULE) || stack.is(ModItems.MACE_FORM_MODULE)
                || stack.is(ModItems.RAILGUN_FORM_MODULE) || stack.is(ModItems.CONSTANT_MINING_MODULE));
    }

    public static PhaseStorage get(ServerPlayer player) {
        return player.server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(PhaseStorage::new, PhaseStorage::load), "ae2lt_phases");
    }

    public Bank own(ServerPlayer player) {
        String name = player.getScoreboardName();
        Bank bank = banks.computeIfAbsent(player.getUUID(), id -> new Bank(name, List.of(), Map.of()));
        if (!bank.ownerName.equals(name)) {
            bank.ownerName = name;
            setDirty();
        }
        return bank;
    }

    public Bank access(ServerPlayer player, UUID owner) {
        if (player.getUUID().equals(owner)) return own(player);
        Bank bank = banks.get(owner);
        return bank != null && bank.permits(player) ? bank : null;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("banks", BANKS.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), banks).getOrThrow());
        return tag;
    }

    static PhaseStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        var result = new PhaseStorage();
        result.banks.putAll(BANKS.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("banks")).getOrThrow());
        return result;
    }
}
