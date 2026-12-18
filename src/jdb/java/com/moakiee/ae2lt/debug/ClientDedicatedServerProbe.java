package com.moakiee.ae2lt.debug;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.HexFormat;
import java.security.MessageDigest;

import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.blockentity.AdvancedWirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.grid.FrequencySecurityLevel;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.ModList;

/** Server-only fixture for the independent client. Run exclusively in a new QA world. */
@EventBusSubscriber(modid = "ae2lt")
public final class ClientDedicatedServerProbe {
    public static final String ORIGINAL_NAME = "Client pair QA";
    public static final String EDITED_NAME = "Client pair edited";
    private static final BlockPos CONTROLLER = new BlockPos(0, 100, 0);
    private static int joins;

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!Boolean.getBoolean("ae2lt.clientDedicatedServerProbe")) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        try {
            require(player.server.isDedicatedServer(), "Expected a dedicated server");
            recordLoadedMods("server");
            if (++joins == 1) {
                var level = player.serverLevel();
                for (var pos : BlockPos.betweenClosed(-4, 99, -4, 4, 104, 5)) {
                    level.setBlockAndUpdate(pos, pos.getY() == 99
                            ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
                level.setBlockAndUpdate(CONTROLLER, ModBlocks.ADVANCED_WIRELESS_OVERLOADED_CONTROLLER.get().defaultBlockState());
                level.setBlockAndUpdate(CONTROLLER.east(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                var frequency = WirelessFrequencyManager.get().createFrequency(player, ORIGINAL_NAME,
                        0x1e90ff, FrequencySecurityLevel.PRIVATE, "");
                ((AdvancedWirelessOverloadedControllerBlockEntity) level.getBlockEntity(CONTROLLER)).setFrequency(frequency.getId());
                var card = new ItemStack(ModItems.OVERLOADED_FREQUENCY_CARD.get());
                OverloadedFrequencyCardItem.bindFrequency(card, frequency.getId(), level.dimension(), CONTROLLER, player.getUUID());
                player.getInventory().clearContent();
                player.getInventory().selected = 0;
                player.setItemInHand(InteractionHand.MAIN_HAND, card);
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(level, .5, 100, 3.5, Set.of(), 180, 0);
            } else {
                validateSavedState(player);
            }
        } catch (Throwable failure) {
            record("FAIL: " + failure);
            throw new AssertionError("Dedicated client fixture failed", failure);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!Boolean.getBoolean("ae2lt.clientDedicatedServerProbe")) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        try {
            validateSavedState(player);
            record("PASS: joins=" + joins + "; server retained card binding, independent channel/FE switches and edited frequency.");
        } catch (Throwable failure) {
            record("FAIL: " + failure);
        }
    }

    private static void validateSavedState(ServerPlayer player) {
        var data = OverloadedFrequencyCardItem.getData(player.getMainHandItem());
        require(data.isBound() && data.autoConnect() && data.autoConnectEnergy(), "Server card state was lost");
        var frequency = WirelessFrequencyManager.get().getFrequency(data.frequencyId());
        require(frequency != null && EDITED_NAME.equals(frequency.getName()), "Server edit receipt was lost");
    }

    private static void record(String result) {
        try {
            Files.writeString(Path.of("client-dedicated-server-result.txt"), result + "\n");
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    public static void recordLoadedMods(String side) throws Exception {
        var loaded = new LinkedHashMap<String, Object>();
        for (var mod : ModList.get().getMods()) {
            var file = mod.getOwningFile().getFile().getFilePath();
            var entry = new LinkedHashMap<String, String>();
            entry.put("version", mod.getVersion().toString());
            entry.put("source", file.getFileName().toString());
            if (Files.isRegularFile(file)) {
                var hash = MessageDigest.getInstance("SHA-256");
                try (var input = Files.newInputStream(file)) {
                    byte[] buffer = new byte[65536];
                    int count;
                    while ((count = input.read(buffer)) != -1) hash.update(buffer, 0, count);
                }
                entry.put("sha256", HexFormat.of().formatHex(hash.digest()));
            }
            loaded.put(mod.getModId(), entry);
        }
        Files.writeString(Path.of("client-pair-" + side + "-loaded.json"),
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(
                        Map.of("java", System.getProperty("java.version"), "mods", loaded)) + "\n");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
