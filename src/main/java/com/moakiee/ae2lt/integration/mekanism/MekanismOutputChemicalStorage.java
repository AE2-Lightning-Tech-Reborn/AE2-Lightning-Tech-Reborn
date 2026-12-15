package com.moakiee.ae2lt.integration.mekanism;

import java.util.Arrays;
import java.util.HashMap;
import java.util.function.Supplier;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import mekanism.api.MekanismRegistries;
import mekanism.api.chemical.ChemicalResource;
import mekanism.api.chemical.IChemicalTank;
import mekanism.common.capabilities.Capabilities;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.interfaces.ISideConfiguration;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Product chemical view using Applied Mekanistics key discovery and the live native sided capability. */
public final class MekanismOutputChemicalStorage implements MEStorage {
    private static final Identifier CHEMICAL_KEY_TYPE = Identifier.fromNamespaceAndPath("appmek", "chemical");
    private final MEStorage discovery;
    private final Supplier<? extends ResourceHandler<ChemicalResource>> capability;
    private final Supplier<ConfigInfo> config;
    private final Supplier<RegistryAccess> registries;

    MekanismOutputChemicalStorage(MEStorage discovery,
            Supplier<? extends ResourceHandler<ChemicalResource>> capability, Supplier<ConfigInfo> config,
            Supplier<RegistryAccess> registries) {
        this.discovery = discovery;
        this.capability = capability;
        this.config = config;
        this.registries = registries;
    }

    public static MEStorage restrict(BlockEntity blockEntity, Direction face, MEStorage fallback) {
        if (!(blockEntity instanceof ISideConfiguration configuration)
                || configuration.getConfig() == null
                || configuration.getConfig().getConfig(TransmissionType.CHEMICAL) == null) return fallback;
        return new MekanismOutputChemicalStorage(fallback, () -> {
            var level = blockEntity.getLevel();
            return level == null || blockEntity.isRemoved() ? null : level.getCapability(Capabilities.CHEMICAL.block(),
                    blockEntity.getBlockPos(), blockEntity.getBlockState(), blockEntity, face);
        }, () -> configuration.getConfig().getConfig(TransmissionType.CHEMICAL), () -> {
            var level = blockEntity.getLevel();
            return level == null || blockEntity.isRemoved() ? null : level.registryAccess();
        });
    }

    static boolean isChemicalKey(AEKey key) {
        return CHEMICAL_KEY_TYPE.equals(key.getType().getId());
    }

    private int[] productTanks(ResourceHandler<ChemicalResource> exposed) {
        if (exposed == null) return new int[0];
        var tanks = MekanismNativeContainers.view(exposed, IChemicalTank.class);
        var chemicalConfig = config.get();
        if (chemicalConfig == null || tanks.size() != exposed.size()) return new int[0];
        int count = 0;
        var result = new int[tanks.size()];
        for (int i = 0; i < tanks.size(); i++) {
            if (MekanismOutputRoles.isProductTank(chemicalConfig, tanks.get(i))) result[count++] = i;
        }
        return Arrays.copyOf(result, count);
    }

    @Override
    public void getAvailableStacks(KeyCounter out) {
        var exposed = capability.get();
        var amounts = new HashMap<Identifier, Long>();
        for (int tank : productTanks(exposed)) {
            var resource = exposed.getResource(tank);
            if (!resource.isEmpty()) resource.typeHolder().unwrapKey().ifPresent(key ->
                    amounts.merge(key.identifier(), exposed.getAmountAsLong(tank), Long::sum));
        }
        if (amounts.isEmpty()) return;
        var all = new KeyCounter();
        discovery.getAvailableStacks(all);
        for (var entry : all) {
            var key = entry.getKey();
            if (!isChemicalKey(key)) continue;
            Long amount = amounts.get(key.getId());
            if (amount != null && amount > 0) out.add(key, amount);
        }
    }

    @Override
    public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
        if (amount <= 0 || !isChemicalKey(what)) return 0;
        var exposed = capability.get();
        int requested = (int) Math.min(amount, Integer.MAX_VALUE);
        int extracted = 0;
        try (var transaction = Transaction.openRoot()) {
            for (int tank : productTanks(exposed)) {
                var stored = exposed.getResource(tank);
                if (stored.isEmpty() || !what.getId().equals(stored.typeHolder().unwrapKey()
                        .map(key -> key.identifier()).orElse(null))) continue;
                extracted += exposed.extract(tank, stored, requested - extracted, transaction);
                if (extracted == requested) break;
            }
            if (mode == Actionable.MODULATE) transaction.commit();
        }
        return extracted;
    }

    @Override
    public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
        if (amount <= 0 || !isChemicalKey(what)) return 0;
        var access = registries.get();
        if (access == null) return 0;
        var chemical = access.lookup(MekanismRegistries.Keys.CHEMICAL).flatMap(registry -> registry.get(what.getId()))
                .map(ChemicalResource::of).orElse(ChemicalResource.EMPTY);
        if (chemical.isEmpty()) return 0;
        var exposed = capability.get();
        int requested = (int) Math.min(amount, Integer.MAX_VALUE);
        int inserted = 0;
        try (var transaction = Transaction.openRoot()) {
            for (int tank : productTanks(exposed)) {
                inserted += exposed.insert(tank, chemical, requested - inserted, transaction);
                if (inserted == requested) break;
            }
            if (mode == Actionable.MODULATE) transaction.commit();
        }
        return inserted;
    }

    @Override public Component getDescription() { return discovery.getDescription(); }
}
