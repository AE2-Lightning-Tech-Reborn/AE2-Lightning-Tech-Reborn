package com.moakiee.ae2lt.logic.energy;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** World-owned balances survive removal of their source node; node NBT stores only a claim ID. */
public final class WirelessEnergyLedger extends SavedData {
    public record Origin(String dimension, long pos, String source, UUID player) {}
    public record Balance(UUID id, Origin origin, long available, long uncertain, String convertedAe, long unresolvedFeWithdrawal) {}
    private final Map<UUID, Origin> origins = new LinkedHashMap<>();
    private final Map<UUID, EnergyEscrow> accounts = new LinkedHashMap<>();
    private final Map<UUID, AeEnergyBalance> convertedAe = new LinkedHashMap<>();
    // Transient aliases are passed in AE2 node migration data, never restored from disk.
    // They only join attempt budgets; they confer no energy ownership.
    private final Map<UUID, EnergyTickBudget> tickBudgets = new LinkedHashMap<>();
    private long budgetTick = Long.MIN_VALUE;
    private void budgetTick(long tick) {
        if (budgetTick != tick) { tickBudgets.clear(); budgetTick = tick; }
    }
    void registerBudget(EnergyTickBudget budget) {
        budgetTick(budget.tick); tickBudgets.put(budget.id, budget);
    }
    EnergyTickBudget transferredBudget(long tick, UUID id) {
        budgetTick(tick); return tickBudgets.get(id);
    }
    public static WirelessEnergyLedger get(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        return server.overworld().getDataStorage().computeIfAbsent(
                new net.minecraft.world.level.saveddata.SavedDataType<>(
                        net.minecraft.resources.Identifier.fromNamespaceAndPath("ae2lt", "wireless_energy_ledger"), WirelessEnergyLedger::new,
                        CompoundTag.CODEC.xmap(tag -> load(tag, server.registryAccess()),
                                data -> data.save(new CompoundTag(), server.registryAccess()))));
    }
    public EnergyEscrow claim(UUID id, appeng.api.networking.IGridNode node) {
        if (!origins.containsKey(id)) {
            var owner = node.getOwner();
            var be = owner instanceof net.minecraft.world.level.block.entity.BlockEntity block ? block
                    : owner instanceof appeng.parts.AEBasePart part ? part.getBlockEntity() : null;
            if (be != null) {
                origins.put(id, new Origin(node.getLevel().dimension().identifier().toString(), be.getBlockPos().asLong(),
                        owner.getClass().getName(), node.getOwningPlayerProfileId()));
                setDirty();
            }
        }
        return account(id);
    }
    /** Data for a future permission-gated diagnostics UI; no withdrawal or reassignment is exposed. */
    public java.util.List<Balance> inspect(UUID viewer, boolean administrator) {
        return accounts.entrySet().stream().filter(e -> administrator
                || (origins.get(e.getKey()) != null && viewer.equals(origins.get(e.getKey()).player())))
                .map(e -> new Balance(e.getKey(), origins.get(e.getKey()), e.getValue().available(), e.getValue().uncertain(),
                        convertedAe.containsKey(e.getKey()) ? convertedAe.get(e.getKey()).saved() : "0",
                        convertedAe.containsKey(e.getKey()) ? convertedAe.get(e.getKey()).pendingFeWithdrawal() : 0)).toList();
    }
    public EnergyEscrow account(UUID id) {
        return accounts.computeIfAbsent(id, ignored -> {
            setDirty();
            return new EnergyEscrow(0, 0, this::setDirty);
        });
    }
    public AeEnergyBalance aeAccount(UUID id) {
        account(id);
        return convertedAe.computeIfAbsent(id, ignored -> new AeEnergyBalance("0", this::setDirty));
    }
    EnergyEscrow peekAccount(UUID id) { return accounts.getOrDefault(id, new EnergyEscrow(0, 0, () -> {})); }
    AeEnergyBalance peekAeAccount(UUID id) { return convertedAe.getOrDefault(id, new AeEnergyBalance("0", () -> {})); }
    static WirelessEnergyLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        var ledger = new WirelessEnergyLedger();
        var list = tag.getListOrEmpty("accounts");
        for (int i = 0; i < list.size(); i++) {
            var row = list.getCompoundOrEmpty(i);
            if (!row.read("id", net.minecraft.core.UUIDUtil.CODEC).isPresent()) continue;
            // Invalid balances must not silently turn into fresh spendable FE.
            if (row.contains("dimension")) ledger.origins.putIfAbsent(row.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), new Origin(
                    row.getStringOr("dimension", ""), row.getLongOr("pos", 0L), row.getStringOr("source", ""),
                    row.read("player", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? row.read("player", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null));
            ledger.accounts.putIfAbsent(row.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), new EnergyEscrow(
                    row.getLongOr("available", 0L), row.getLongOr("uncertain", 0L), ledger::setDirty));
            ledger.convertedAe.putIfAbsent(row.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), new AeEnergyBalance(row.getStringOr("convertedAe", ""),
                    row.getLongOr("unresolvedFeWithdrawal", 0L), ledger::setDirty));
        }
        return ledger;
    }
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        accounts.forEach((id, account) -> {
            var row = new CompoundTag();
            row.store("id", net.minecraft.core.UUIDUtil.CODEC, id);
            row.putLong("available", account.available());
            row.putLong("uncertain", account.uncertain());
            if (convertedAe.containsKey(id)) {
                row.putString("convertedAe", convertedAe.get(id).saved());
                row.putLong("unresolvedFeWithdrawal", convertedAe.get(id).pendingFeWithdrawal());
            }
            var origin = origins.get(id);
            if (origin != null) {
                row.putString("dimension", origin.dimension()); row.putLong("pos", origin.pos());
                row.putString("source", origin.source());
                if (origin.player() != null) row.store("player", net.minecraft.core.UUIDUtil.CODEC, origin.player());
            }
            list.add(row);
        });
        tag.put("accounts", list);
        return tag;
    }
}
