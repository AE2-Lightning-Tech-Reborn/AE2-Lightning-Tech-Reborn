package com.moakiee.ae2lt.debug;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.ui.NativeUi;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Opt-in: opens every migrated machine's native UI in a generated world, checks that it is an LDLib container
 * screen with the machine's slots in front of the player's inventory, and takes one screenshot per machine.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class NativeMachinesClientProbe {
    private static final BlockPos POS = new BlockPos(0, 100, 0);
    private static final List<Supplier<Block>> MACHINES = List.of(
            () -> ModBlocks.TESLA_COIL.get(), () -> ModBlocks.ATMOSPHERIC_IONIZER.get(),
            () -> ModBlocks.LIGHTNING_COLLECTOR.get(), () -> ModBlocks.LIGHTNING_ASSEMBLY_CHAMBER.get(),
            () -> ModBlocks.LIGHTNING_SIMULATION_CHAMBER.get(), () -> ModBlocks.MINING_FACTORY.get(),
            () -> ModBlocks.CRYSTAL_CATALYZER.get(), () -> ModBlocks.PIGMEE_CRYSTAL_CATALYZER.get(),
            () -> ModBlocks.OVERLOAD_PROCESSING_FACTORY.get(), () -> ModBlocks.OVERLOADED_IO_PORT.get(),
            () -> ModBlocks.PIGMEE_MOLECULAR_ASSEMBLER.get(), () -> ModBlocks.OVERLOADED_INTERFACE.get());
    private static boolean started, done;
    private static int ticks, step, machine;
    private static volatile Throwable serverFailure;
    private static volatile Boolean opened;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.nativeMachinesProbe") || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!started) {
                if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                        || mc.getOverlay() != null) return;
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(4);
                mc.options.guiScale().set(2);
                mc.getWindow().setWindowed(1000, 800);
                mc.resizeDisplay();
                started = true;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("NativeMachines-" + System.currentTimeMillis(),
                        new LevelSettings("Native machines validation", GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
                return;
            }
            if (++ticks > 6000) throw new AssertionError("Client validation timed out");
            if (serverFailure != null) throw new AssertionError("Server fixture", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null || ticks % 20 != 0) return;
            if (machine == MACHINES.size()) {
                report(mc, "PASS: " + MACHINES.size() + " native machine UIs opened as LDLib container screens");
                return;
            }
            switch (step) {
                case 0 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = level.getServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.teleportTo(level, .5, 101, 2.5, Set.of(), 180, 25);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    level.setBlockAndUpdate(POS, MACHINES.get(machine).get().defaultBlockState());
                    opened = null;
                });
                case 1 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = level.getServer().getPlayerList().getPlayer(mc.player.getUUID());
                    opened = NativeUi.open(player, level.getBlockEntity(POS));
                });
                case 2 -> {
                    require(Boolean.TRUE.equals(opened), "The native UI was not opened for machine " + machine);
                    require(mc.screen instanceof ModularUIContainerScreen,
                            "Machine " + machine + " opened " + mc.screen);
                    require(mc.player.containerMenu.slots.size() > 36,
                            "Machine " + machine + " has no slots in front of the inventory");
                    Screenshot.grab(mc.gameDirectory, "native-machine-" + machine + ".png",
                            mc.getMainRenderTarget(), ignored -> {});
                }
                case 3 -> {
                    mc.player.closeContainer();
                    machine++;
                    step = -1;
                }
                default -> throw new AssertionError("Unexpected step");
            }
            step++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            report(mc, "FAIL machine=" + machine + " step=" + step + ": " + failure);
        }
    }

    private static void server(Minecraft mc, Runnable action) {
        mc.getSingleplayerServer().execute(() -> {
            try {
                action.run();
            } catch (Throwable failure) {
                serverFailure = failure;
            }
        });
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void report(Minecraft mc, String result) {
        System.out.println("NATIVE_MACHINES_CLIENT " + result);
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("probe-result.txt"), result);
        } catch (Exception failure) {
            throw new RuntimeException(failure);
        }
        done = true;
        mc.stop();
    }
}
