package com.moakiee.ae2lt.debug;

import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.client.gui.FrequencyScreen;
import appeng.core.network.serverbound.SwitchGuisPacket;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Opt-in, branch-independent: right-clicks each machine as a player would and screenshots the GUI that opens, so the
 * same probe can run on main (AE2 menus), on the LDLib branch with its AE2 fallback and with native menus. The file
 * prefix comes from {@code -Dae2lt.visualsPrefix}. Never shipped.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class MachineVisualsClientProbe {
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

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.visualsProbe") || done) return;
        var mc = Minecraft.getInstance();
        boolean portAndSupply = Boolean.getBoolean("ae2lt.portSupplyVisualsProbe");
        boolean ionizerOnly = Boolean.getBoolean("ae2lt.ionizerVisualsProbe");
        try {
            if (!started) {
                if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                        || mc.getOverlay() != null) return;
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(4);
                mc.options.guiScale().set(2);
                mc.getWindow().setWindowed(1000, 800);
                mc.resizeDisplay();
                if (ionizerOnly) machine = 1;
                if (portAndSupply) machine = 9;
                started = true;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("Visuals-" + System.currentTimeMillis(),
                        new LevelSettings("Visual comparison", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                                rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
                return;
            }
            if (++ticks > 6000) throw new AssertionError("Client validation timed out");
            if (serverFailure != null) throw new AssertionError("Server fixture", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null || ticks % 20 != 0) return;
            if (machine == MACHINES.size()) {
                report(mc, "DONE: " + MACHINES.size() + " machine screens captured");
                return;
            }
            switch (step) {
                case 0 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = level.getServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.teleportTo(level, .5, 101, 2.5, Set.of(), 180, 25);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    level.setBlockAndUpdate(POS, (portAndSupply && machine == 10 ? ModBlocks.OVERLOADED_POWER_SUPPLY.get()
                            : MACHINES.get(machine).get()).defaultBlockState());
                });
                case 1 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = level.getServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var hit = new BlockHitResult(Vec3.atCenterOf(POS), Direction.UP, POS, false);
                    var state = level.getBlockState(POS);
                    // The player's empty hand: the same path as a right click on the block.
                    state.useWithoutItem(level, player, hit);
                });
                case 2 -> {
                    require(mc.screen != null, "No GUI opened for machine " + machine);
                    if (portAndSupply) {
                        require(mc.screen.getClass().getSimpleName().equals("ModularUIContainerScreen"),
                                "Native GUI did not open");
                        require(mc.player.containerMenu.slots.size() == (machine == 9 ? 55 : 37),
                                "Unexpected slot count");
                    }
                    if (ionizerOnly) {
                        requireNativeIonizer(mc);
                        shot(mc);
                    } else if (Boolean.getBoolean("ae2lt.naturalHover")) {
                        // The pointer is wherever the window left it; capture on the first frame like a player would.
                        shot(mc);
                    } else {
                        // A player's mouse is somewhere over the GUI; deliver the move so both menu systems hover it.
                        mc.screen.mouseMoved(mc.getWindow().getGuiScaledWidth() / 2.0D,
                                mc.getWindow().getGuiScaledHeight() / 2.0D);
                        refreshLdlibHover(mc, mc.getWindow().getGuiScaledWidth() / 2.0F,
                                mc.getWindow().getGuiScaledHeight() / 2.0F);
                    }
                }
                case 3 -> {
                    if (ionizerOnly) {
                        int x = (mc.getWindow().getGuiScaledWidth() - 176) / 2 - 8;
                        int y = (mc.getWindow().getGuiScaledHeight() - 168) / 2 + 32;
                        mc.screen.mouseMoved(x, y);
                        refreshLdlibHover(mc, x, y);
                        require(mc.screen.mouseClicked(x, y, 0), "Ionizer frequency click was not consumed");
                        mc.screen.mouseReleased(x, y, 0);
                    } else if (!Boolean.getBoolean("ae2lt.naturalHover")) {
                        shot(mc);
                    }
                    if (portAndSupply) {
                        int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2;
                        int top = (mc.getWindow().getGuiScaledHeight() - (machine == 9 ? 168 : 166)) / 2;
                        int x = machine == 9 ? left + 88 : left - 8;
                        int y = top + (machine == 9 ? 25 : 54);
                        mc.screen.mouseMoved(x, y);
                        refreshLdlibHover(mc, x, y);
                        require(mc.screen.mouseClicked(x, y, 0), "Mode click was not consumed");
                        mc.screen.mouseReleased(x, y, 0);
                    }
                }
                case 4 -> {
                    if (ionizerOnly) {
                        require(mc.screen instanceof FrequencyScreen frequency
                                && frequency.getMenu().hasParentMenu(), "Frequency screen has no ionizer return path");
                        PacketDistributor.sendToServer(SwitchGuisPacket.returnToParentMenu());
                    } else {
                        if (portAndSupply) {
                            boolean io = machine == 9;
                            server(mc, () -> {
                                var host = mc.getSingleplayerServer().overworld().getBlockEntity(POS);
                                if (io) {
                                    var port = (com.moakiee.ae2lt.blockentity.OverloadedIOPortBlockEntity) host;
                                    require(port.getConfigManager().getSetting(appeng.api.config.Settings.OPERATION_MODE)
                                            == appeng.api.config.OperationMode.FILL, "I/O direction did not change");
                                } else {
                                    var supply = (com.moakiee.ae2lt.blockentity.OverloadedPowerSupplyBlockEntity) host;
                                    require(supply.getMode() == com.moakiee.ae2lt.blockentity
                                            .OverloadedPowerSupplyBlockEntity.PowerMode.OVERLOAD,
                                            "Power supply mode did not change");
                                }
                            });
                            break;
                        }
                        mc.player.closeContainer();
                        machine++;
                        step = -1;
                    }
                }
                case 5 -> {
                    if (portAndSupply) {
                        mc.player.closeContainer();
                        if (++machine == 11) {
                            report(mc, "PASS: native overloaded I/O port and power supply screenshots and mode clicks");
                            return;
                        }
                        step = -1;
                        break;
                    }
                    requireNativeIonizer(mc);
                    report(mc, "PASS: ionizer opened without the native-menu flag and returned from frequency setup");
                }
                default -> throw new AssertionError("Unexpected step");
            }
            step++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            report(mc, "FAIL machine=" + machine + " step=" + step + ": " + failure);
        }
    }

    private static void requireNativeIonizer(Minecraft mc) {
        require(mc.screen != null && mc.screen.getClass().getSimpleName().equals("ModularUIContainerScreen"),
                "Ionizer did not open a native screen: " + mc.screen);
        require(mc.player.containerMenu.slots.size() == 37, "Ionizer did not expose its slot and 36 player slots");
    }

    /** Reflection keeps this probe compiling on main, which has no LDLib: only an LDLib screen has anything to refresh. */
    private static void refreshLdlibHover(Minecraft mc, float x, float y) {
        try {
            var type = Class.forName("com.lowdragmc.lowdraglib2.gui.ui.ModularUI");
            var ui = type.getMethod("of", net.minecraft.client.gui.screens.Screen.class).invoke(null, mc.screen);
            type.getMethod("refreshHoveredElement", float.class, float.class).invoke(ui, x, y);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Not an LDLib screen.
        }
    }

    private static void shot(Minecraft mc) {
        Screenshot.grab(mc.gameDirectory, System.getProperty("ae2lt.visualsPrefix", "visual") + "-" + machine + ".png",
                mc.getMainRenderTarget(), ignored -> {});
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
        System.out.println("MACHINE_VISUALS_CLIENT " + result);
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("probe-result.txt"), result);
        } catch (Exception failure) {
            throw new RuntimeException(failure);
        }
        done = true;
        mc.stop();
    }
}
