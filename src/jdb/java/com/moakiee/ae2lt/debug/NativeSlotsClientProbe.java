package com.moakiee.ae2lt.debug;

import appeng.core.network.serverbound.SwitchGuisPacket;
import appeng.api.config.RedstoneMode;
import appeng.core.definitions.AEItems;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.moakiee.ae2lt.blockentity.LightningCollectorBlockEntity;
import com.moakiee.ae2lt.blockentity.MiningFactoryBlockEntity;
import com.moakiee.ae2lt.blockentity.TeslaCoilBlockEntity;
import com.moakiee.ae2lt.blockentity.LightningAssemblyChamberBlockEntity;
import com.moakiee.ae2lt.blockentity.LightningSimulationChamberBlockEntity;
import com.moakiee.ae2lt.block.TeslaCoilBlock;
import com.moakiee.ae2lt.client.gui.FrequencyScreen;
import com.moakiee.ae2lt.blockentity.AtmosphericIonizerBlockEntity;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilMode;
import com.moakiee.ae2lt.ui.NativeUi;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Opt-in: drives the native Mining Factory UI with real mouse clicks and menu clicks and checks the server's
 * inventories after each one, so "items can be put in and taken out of slots" is tested, not assumed.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class NativeSlotsClientProbe {
    private static final BlockPos POS = new BlockPos(0, -60, 0);
    private static boolean started, done;
    private static int ticks, step;
    private static volatile Throwable serverFailure;
    private static volatile String serverState = "";
    private static volatile SingleSlotState singleSlotState;
    private static volatile TeslaState teslaState;
    private static volatile ChamberState chamberState;
    private static final List<String> LOG = new ArrayList<>();

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.nativeSlotsProbe") || done) return;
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
                mc.createWorldOpenFlows().createFreshLevel("NativeSlots-" + System.currentTimeMillis(),
                        new LevelSettings("Native slots validation", GameType.SURVIVAL, false, Difficulty.PEACEFUL,
                                true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
                return;
            }
            if (++ticks > 3000) throw new AssertionError("Client validation timed out");
            if (serverFailure != null) throw new AssertionError("Server fixture", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null) return;
            boolean simulationProbe = Boolean.getBoolean("ae2lt.simulationSlotsProbe");
            if (simulationProbe || Boolean.getBoolean("ae2lt.assemblySlotsProbe")) {
                if (step >= 3 && ticks % 20 == 10) {
                    server(mc, () -> {
                        var host = player(mc).level().getBlockEntity(POS);
                        if (host instanceof LightningSimulationChamberBlockEntity simulation) {
                            chamberState = new ChamberState(simulation.getInventory().getStackInSlot(0).getCount(),
                                    simulation.getInventory().getStackInSlot(4).copy(), simulation.isAutoExportEnabled(),
                                    simulation.getAllowedOutputs());
                        } else if (host instanceof LightningAssemblyChamberBlockEntity assembly) {
                            chamberState = new ChamberState(assembly.getInventory().getStackInSlot(0).getCount(),
                                    assembly.getInventory().getStackInSlot(10).copy(), assembly.isAutoExportEnabled(),
                                    assembly.getAllowedOutputs());
                        }
                    });
                }
                if (ticks % 20 == 0) {
                    tickChamber(mc, simulationProbe);
                    step++;
                }
                return;
            }
            if (Boolean.getBoolean("ae2lt.teslaSlotsProbe")) {
                if (step >= 3 && step <= 10 && ticks % 20 == 10) {
                    server(mc, () -> {
                        var player = player(mc);
                        var coil = (TeslaCoilBlockEntity) player.level().getBlockEntity(POS);
                        teslaState = new TeslaState(coil.getInventory().getStackInSlot(0).getCount(),
                                coil.getInstalledMatrixCount() > 0, coil.getRedstoneControl().hasCard(),
                                coil.getSelectedMode(), coil.getRedstoneControl().getMode(),
                                player.containerMenu.getCarried().getCount());
                    });
                }
                if (ticks % 20 == 0) {
                    tickTesla(mc);
                    step++;
                }
                return;
            }
            var machine = Boolean.getBoolean("ae2lt.collectorSlotsProbe") ? SingleSlotMachine.COLLECTOR
                    : Boolean.getBoolean("ae2lt.ionizerSlotsProbe") ? SingleSlotMachine.IONIZER : null;
            if (machine != null && step >= 3 && step <= 9 && ticks % 20 == 10) {
                readSingleSlotState(mc, machine);
            }
            if (ticks % 20 != 0) return;
            if (machine != null) {
                tickSingleSlot(mc, machine);
                step++;
                return;
            }
            switch (step) {
                case 0 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = player(mc);
                    player.teleportTo(level, .5, -60, 2.5, Set.of(), 180, 25);
                    level.setBlockAndUpdate(POS, ModBlocks.MINING_FACTORY.get().defaultBlockState());
                    player.getInventory().clearContent();
                });
                case 1 -> server(mc, () -> serverState = "open=" + NativeUi.open(player(mc),
                        mc.getSingleplayerServer().overworld().getBlockEntity(POS)));
                case 2 -> {
                    LOG.add(serverState + " screen=" + mc.screen);
                    require(mc.screen != null && ModularUI.of(mc.screen) != null, "No LDLib screen: " + LOG);
                    var slots = slots(mc);
                    LOG.add("screen=" + mc.screen.getClass().getSimpleName() + " itemSlots=" + slots.size()
                            + " menuSlots=" + mc.player.containerMenu.slots.size());
                    for (int i = 0; i < Math.min(3, slots.size()); i++) {
                        var e = slots.get(i);
                        LOG.add("  elementSlot" + i + " menuIndex=" + e.getSlot().index + " pos=" + e.getPositionX() + ","
                                + e.getPositionY() + " vanillaXY=" + e.getSlot().x + "," + e.getSlot().y);
                    }
                    // Carry eight iron ore and click the factory's input slot (menu slot 0).
                    server(mc, () -> {
                        var p = player(mc);
                        p.containerMenu.setCarried(new ItemStack(Items.IRON_ORE, 8));
                        p.containerMenu.broadcastChanges();
                    });
                }
                case 3 -> {
                    // Move the real cursor onto the slot; LDLib reads the cursor to decide what is hovered.
                    var hovered = slots(mc).stream().filter(slot -> slot.getSlot().index == 0).findFirst().orElseThrow();
                    double scale = mc.getWindow().getGuiScale();
                    org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(),
                            (hovered.getPositionX() + 8) * scale, (hovered.getPositionY() + 8) * scale);
                }
                case 4 -> net.minecraft.client.Screenshot.grab(mc.gameDirectory, "native-slot-hover.png",
                        mc.getMainRenderTarget(), ignored -> { });
                case 5 -> clickMenuSlot(mc, 0, "place into the machine input slot");
                case 6 -> {
                    server(mc, () -> serverState = "input=" + be(mc).getInventory().getStackInSlot(0)
                            + " carried=" + player(mc).containerMenu.getCarried());
                }
                case 7 -> {
                    LOG.add("after place: " + serverState);
                    require(serverState.contains("input=8 minecraft:iron_ore"), "Placing into the machine slot failed: " + serverState);
                    // Take it back with an empty hand.
                    clickMenuSlot(mc, 0, "take from the machine input slot");
                }
                case 8 -> server(mc, () -> serverState = "input=" + be(mc).getInventory().getStackInSlot(0)
                        + " carried=" + player(mc).containerMenu.getCarried());
                case 9 -> {
                    LOG.add("after take: " + serverState);
                    require(serverState.contains("carried=8 minecraft:iron_ore"), "Taking from the machine slot failed: " + serverState);
                    // Drop the carried stack into a player inventory slot (menu slot 20 is in the main inventory).
                    clickMenuSlot(mc, firstPlayerSlot(mc), "place into a player inventory slot");
                }
                case 10 -> server(mc, () -> serverState = "player=" + player(mc).getInventory().countItem(Items.IRON_ORE)
                        + " carried=" + player(mc).containerMenu.getCarried());
                case 11 -> {
                    LOG.add("after player place: " + serverState);
                    require(serverState.contains("player=8"), "Placing into a player slot failed: " + serverState);
                    // Quick-move that stack into the machine, as Shift-click does.
                    mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, firstPlayerSlot(mc), 0,
                            ClickType.QUICK_MOVE, mc.player);
                }
                case 12 -> server(mc, () -> serverState = "input=" + be(mc).getInventory().getStackInSlot(0)
                        + " player=" + player(mc).getInventory().countItem(Items.IRON_ORE));
                case 13 -> {
                    LOG.add("after quick move: " + serverState);
                    require(serverState.contains("input=8 minecraft:iron_ore"), "Quick-moving into the machine failed: " + serverState);
                    mc.player.closeContainer();
                    report(mc, "PASS: " + String.join(" | ", LOG));
                    return;
                }
                default -> throw new AssertionError("Unexpected step");
            }
            step++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            report(mc, "FAIL step=" + step + ": " + failure + " | " + String.join(" | ", LOG));
        }
    }

    private record ChamberState(int input, ItemStack output, boolean autoExport,
            Set<appeng.api.orientation.RelativeSide> sides) {}

    private static void tickChamber(Minecraft mc, boolean simulation) {
        String machine = simulation ? "simulation" : "assembly";
        int inputs = simulation ? 3 : 9;
        int output = inputs + 1;
        int upgrade = output + 1;
        int firstPlayer = upgrade + 4;
        int totalSlots = firstPlayer + 36;
        int height = simulation ? 178 : 198;
        int firstInputX = simulation ? 39 : 29;
        int firstInputY = simulation ? 22 : 31;
        int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2;
        int top = (mc.getWindow().getGuiScaledHeight() - height) / 2;
        int pageX = (mc.getWindow().getGuiScaledWidth() - 93) / 2;
        int pageY = (mc.getWindow().getGuiScaledHeight() - 92) / 2;
        switch (step) {
            case 0 -> server(mc, () -> {
                var player = player(mc);
                var level = player.level();
                player.teleportTo(.5, -60, 2.5);
                var block = simulation ? ModBlocks.LIGHTNING_SIMULATION_CHAMBER.get()
                        : ModBlocks.LIGHTNING_ASSEMBLY_CHAMBER.get();
                level.setBlockAndUpdate(POS, block.defaultBlockState());
                var host = level.getBlockEntity(POS);
                var inventory = simulation ? ((LightningSimulationChamberBlockEntity) host).getInventory()
                        : ((LightningAssemblyChamberBlockEntity) host).getInventory();
                inventory.setItemDirect(output, new ItemStack(Items.DIAMOND, 80));
                player.getInventory().clearContent();
                player.getInventory().setItem(9, new ItemStack(Items.IRON_INGOT, 16));
                player.getInventory().setItem(10, new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get()));
                player.getInventory().setItem(11, AEItems.SPEED_CARD.stack());
            });
            case 1 -> server(mc, () -> {
                var player = player(mc);
                player.level().getBlockState(POS).useWithoutItem(player.level(), player,
                        new BlockHitResult(Vec3.atCenterOf(POS), Direction.UP, POS, false));
            });
            case 2 -> {
                require(mc.screen != null && ModularUI.of(mc.screen) != null && slots(mc).size() == totalSlots,
                        "Expected native " + machine + " screen with " + totalSlots + " slots");
                for (int i = 0; i < inputs; i++) {
                    assertSlotPosition(mc, i, left + firstInputX + (simulation ? 0 : i % 3 * 18),
                            top + firstInputY + (simulation ? i : i / 3) * 18);
                }
                assertSlotPosition(mc, inputs, left + (simulation ? 65 : 126), top + (simulation ? 40 : 16));
                assertSlotPosition(mc, output, left + (simulation ? 119 : 126), top + (simulation ? 41 : 49));
                for (int i = 0; i < 4; i++) assertSlotPosition(mc, i + upgrade, left + 175, top + 6 + i * 18);
                for (int i = 0; i < 36; i++) {
                    int y = (simulation ? 94 : 115) + (i < 27 ? i / 9 * 18 : 58);
                    assertSlotPosition(mc, i + firstPlayer, left + 8 + i % 9 * 18, top + y);
                }
                clickMenuSlot(mc, firstPlayer, "pick up chamber input");
                clickMenuSlot(mc, output, "try placing an input into the occupied output");
            }
            case 3 -> {
                require(chamberState.output().is(Items.DIAMOND) && chamberState.output().getCount() == 80
                                && mc.player.containerMenu.getCarried().is(Items.IRON_INGOT),
                        "Occupied chamber output accepted a foreign item");
                clickMenuSlot(mc, 0, "place input");
                clickMenuSlot(mc, firstPlayer + 1, "pick up matrix");
                clickMenuSlot(mc, inputs, "place matrix");
                quickMove(mc, firstPlayer + 2);
            }
            case 4 -> {
                var menu = mc.player.containerMenu;
                require(chamberState.input() == 16 && menu.getSlot(0).getItem().is(Items.IRON_INGOT)
                        && menu.getSlot(inputs).getItem().is(ModItems.LIGHTNING_COLLAPSE_MATRIX.get())
                        && menu.getSlot(upgrade).getItem().is(AEItems.SPEED_CARD.asItem()), "Chamber slots did not synchronize");
                Screenshot.grab(mc.gameDirectory, machine + "-filled.png", mc.getMainRenderTarget(), ignored -> {});
                clickMenuSlot(mc, output, "take at most one normal stack from output");
            }
            case 5 -> {
                require(chamberState.output().getCount() == 16 && mc.player.containerMenu.getCarried().getCount() == 64,
                        "Chamber output pickup did not cap the stack");
                clickMenuSlot(mc, firstPlayer, "return output to inventory");
                quickMove(mc, output);
                click(mc, left - 8, top + 54, 0, "move inputs to output");
            }
            case 6 -> {
                require(chamberState.input() == 0 && chamberState.output().is(Items.IRON_INGOT)
                        && chamberState.output().getCount() == 16 && mc.player.getInventory().countItem(Items.DIAMOND) == 80,
                        "Chamber manual input transfer or output quick move lost items");
                click(mc, left - 8, top + 76, 0, "turn on auto export");
            }
            case 7 -> {
                require(chamberState.autoExport(), "Auto export toggle did not reach machine");
                click(mc, left - 8, top + 98, 0, "open output configuration");
            }
            case 8 -> {
                Screenshot.grab(mc.gameDirectory, machine + "-output.png", mc.getMainRenderTarget(), ignored -> {});
                click(mc, pageX + 42, pageY + 46, 0, "toggle front output");
            }
            case 9 -> {
                require(chamberState.sides().equals(Set.of(appeng.api.orientation.RelativeSide.FRONT)),
                        "Output side toggle did not synchronize");
                click(mc, pageX + 78, pageY + 76, 0, "clear output sides");
            }
            case 10 -> {
                require(chamberState.sides().isEmpty(), "Output sides were not cleared");
                require(mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0), "Escape was not handled");
            }
            case 11 -> {
                assertSlotPosition(mc, 0, left + firstInputX, top + firstInputY);
                click(mc, left - 8, top + 32, 0, "open frequency setup");
            }
            case 12 -> {
                require(mc.screen instanceof FrequencyScreen frequency && frequency.getMenu().hasParentMenu(),
                        "Frequency setup has no assembly return");
                PacketDistributor.sendToServer(SwitchGuisPacket.returnToParentMenu());
            }
            case 13 -> {
                require(mc.screen != null && ModularUI.of(mc.screen) != null && slots(mc).size() == totalSlots,
                        "Frequency setup did not return to the chamber");
                if (!simulation) {
                    report(mc, "PASS: assembly slots, large output, manual transfer, auto export, output setup and frequency return");
                    return;
                }
                server(mc, () -> {
                    var host = (LightningSimulationChamberBlockEntity) player(mc).level().getBlockEntity(POS);
                    var registries = host.getLevel().registryAccess();
                    var data = host.saveWithoutMetadata(registries);
                    var recipe = new com.moakiee.ae2lt.machine.lightningchamber.recipe.LightningSimulationLockedRecipe(
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ae2lt", "probe_recipe"),
                            new ItemStack(Items.DIAMOND), 10_000, 1,
                            com.moakiee.ae2lt.me.key.LightningKey.Tier.HIGH_VOLTAGE, new int[] {1, 0, 0});
                    data.put("LockedRecipe", recipe.toTag(registries));
                    data.putLong("ConsumedEnergy", 5_000);
                    host.loadTag(data, registries);
                    // Freeze recipe processing while the client draws the saved halfway state.
                    host.getMainNode().ifPresent((grid, node) -> grid.getTickManager().sleepDevice(node));
                    require(host.getProgress() == 0.5, "Failed to seed half-complete simulation");
                });
            }
            case 14 -> {
                var frames = ModularUI.of(mc.screen).getAllElements().stream()
                        .filter(com.lowdragmc.lowdraglib2.gui.ui.elements.ProgressBar.class::isInstance)
                        .map(com.lowdragmc.lowdraglib2.gui.ui.elements.ProgressBar.class::cast)
                        .filter(bar -> bar.getSizeWidth() == 50 && bar.getSizeHeight() == 46)
                        .map(bar -> bar.getValue().intValue()).sorted().toList();
                require(frames.equals(List.of(11, 12)), "Half-complete progress frames: " + frames);
                Screenshot.grab(mc.gameDirectory, "simulation-progress.png", mc.getMainRenderTarget(), ignored -> {});
                report(mc, "PASS: simulation slots, large output, manual transfer, auto export, output setup, "
                        + "frequency return and the half-complete segmented progress overlay");
            }
            default -> throw new AssertionError("Unexpected assembly step");
        }
    }

    private static void tickTesla(Minecraft mc) {
        var dust = ModItems.OVERLOAD_CRYSTAL_DUST.get();
        var matrix = ModItems.LIGHTNING_COLLAPSE_MATRIX.get();
        var card = AEItems.REDSTONE_CARD.asItem();
        int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2;
        int top = (mc.getWindow().getGuiScaledHeight() - 178) / 2;
        switch (step) {
            case 0 -> server(mc, () -> {
                var level = mc.getSingleplayerServer().overworld();
                var player = player(mc);
                player.teleportTo(level, .5, -60, 2.5, Set.of(), 180, 25);
                var state = ModBlocks.TESLA_COIL.get().defaultBlockState();
                level.setBlockAndUpdate(POS, state);
                level.setBlockAndUpdate(POS.above(), state.setValue(TeslaCoilBlock.HALF, DoubleBlockHalf.UPPER));
                player.getInventory().clearContent();
                player.getInventory().setItem(9, new ItemStack(dust, 64));
                player.getInventory().setItem(10, new ItemStack(dust, 64));
                player.getInventory().setItem(11, new ItemStack(dust, 32));
                player.getInventory().setItem(12, new ItemStack(matrix));
                player.getInventory().setItem(13, new ItemStack(card));
                player.getInventory().setItem(14, new ItemStack(Items.STONE));
            });
            case 1 -> server(mc, () -> {
                var level = mc.getSingleplayerServer().overworld();
                var upper = POS.above();
                level.getBlockState(upper).useWithoutItem(level, player(mc),
                        new BlockHitResult(Vec3.atCenterOf(upper), Direction.UP, upper, false));
            });
            case 2 -> {
                require(mc.screen != null && ModularUI.of(mc.screen) != null, "Expected native coil screen: " + mc.screen);
                require(slots(mc).size() == 39 && mc.player.containerMenu.slots.size() == 39,
                        "Expected 39 tiles and menu slots; found " + slots(mc).size()
                                + " tiles and " + mc.player.containerMenu.slots.size() + " menu slots");
                assertSlotPosition(mc, 0, left + 80, top + 31);
                assertSlotPosition(mc, 1, left + 26, top + 31);
                assertSlotPosition(mc, 2, left + 175, top + 6);
                for (int i = 0; i < 36; i++) {
                    assertSlotPosition(mc, i + 3, left + 8 + i % 9 * 18,
                            top + (i < 27 ? 84 + i / 9 * 18 : 142));
                }
                clickMenuSlot(mc, 8, "pick up stone");
                clickMenuSlot(mc, 0, "try stone in dust slot");
                clickMenuSlot(mc, 1, "try stone in matrix slot");
                clickMenuSlot(mc, 2, "try stone in upgrade slot");
            }
            case 3 -> {
                requireTeslaState(mc, 0, false, false, 1);
                require(mc.player.containerMenu.getCarried().is(Items.STONE), "Stone was not retained on the cursor");
                Screenshot.grab(mc.gameDirectory, "tesla-empty.png", mc.getMainRenderTarget(), ignored -> {});
                clickMenuSlot(mc, 8, "return stone");
                clickMenuSlot(mc, 3, "pick up dust");
                clickMenuSlot(mc, 0, "place dust");
            }
            case 4 -> {
                requireTeslaState(mc, 64, false, false, 0);
                quickMove(mc, 4);
                quickMove(mc, 5);
                clickMenuSlot(mc, 6, "pick up matrix");
                clickMenuSlot(mc, 1, "place matrix");
                quickMove(mc, 7);
            }
            case 5 -> {
                requireTeslaState(mc, 160, true, true, 0);
                require(mc.player.containerMenu.getSlot(0).getItem().is(dust)
                        && mc.player.containerMenu.getSlot(1).getItem().is(matrix)
                        && mc.player.containerMenu.getSlot(2).getItem().is(card), "Items displayed in the wrong slots");
                Screenshot.grab(mc.gameDirectory, "tesla-filled.png", mc.getMainRenderTarget(), ignored -> {});
                click(mc, left - 8, top + 32, 0, "cycle redstone mode");
                click(mc, left - 8, top + 76, 0, "cycle lightning mode");
            }
            case 6 -> {
                require(teslaState.redstone() == RedstoneMode.HIGH_SIGNAL
                        && teslaState.mode() == TeslaCoilMode.EXTREME_HIGH_VOLTAGE, "Toolbar changes did not reach machine");
                click(mc, left - 8, top + 32, 1, "cycle redstone mode backwards");
                clickMenuSlot(mc, 0, "take a standard stack from oversized dust");
            }
            case 7 -> {
                requireTeslaState(mc, 96, true, true, 64);
                require(teslaState.redstone() == RedstoneMode.IGNORE, "Reverse redstone cycle failed");
                clickMenuSlot(mc, 3, "put dust back in inventory");
                quickMove(mc, 0);
                clickMenuSlot(mc, 1, "take matrix", 1);
                clickMenuSlot(mc, 6, "put matrix back");
                quickMove(mc, 2);
            }
            case 8 -> {
                requireTeslaState(mc, 0, false, false, 0);
                require(mc.player.getInventory().countItem(dust) == 160
                        && mc.player.getInventory().countItem(matrix) == 1
                        && mc.player.getInventory().countItem(card) == 1, "Items lost during extraction");
                click(mc, left - 8, top + 32, 0, "open frequency setup after removing upgrade");
            }
            case 9 -> {
                require(mc.screen instanceof FrequencyScreen frequency && frequency.getMenu().hasParentMenu(),
                        "Frequency setup has no Tesla Coil return");
                PacketDistributor.sendToServer(SwitchGuisPacket.returnToParentMenu());
            }
            case 10 -> {
                require(mc.screen != null && ModularUI.of(mc.screen) != null && slots(mc).size() == 39,
                        "Frequency setup did not return to the Tesla Coil");
                report(mc, "PASS: TESLA verified all 39 coordinates, dust/matrix/card clicks, oversized dust, "
                        + "toolbar mode changes and frequency return");
            }
            default -> throw new AssertionError("Unexpected Tesla step");
        }
    }

    private record TeslaState(int dust, boolean matrix, boolean card, TeslaCoilMode mode, RedstoneMode redstone,
            int carried) {}

    private static void requireTeslaState(Minecraft mc, int dust, boolean matrix, boolean card, int carried) {
        var menu = mc.player.containerMenu;
        require(teslaState != null && teslaState.dust() == dust && teslaState.matrix() == matrix
                        && teslaState.card() == card && teslaState.carried() == carried
                        && menu.getSlot(0).getItem().getCount() == dust && menu.getSlot(1).hasItem() == matrix
                        && menu.getSlot(2).hasItem() == card && menu.getCarried().getCount() == carried,
                "Tesla slot state mismatch: server=" + teslaState + ", client=" + menu.getSlot(0).getItem()
                        + "/" + menu.getSlot(1).getItem() + "/" + menu.getSlot(2).getItem()
                        + ", carried=" + menu.getCarried());
    }

    private static void tickSingleSlot(Minecraft mc, SingleSlotMachine machine) {
        var item = machine.item();
        int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2;
        int top = (mc.getWindow().getGuiScaledHeight() - 168) / 2;
        switch (step) {
            case 0 -> server(mc, () -> {
                var level = mc.getSingleplayerServer().overworld();
                var player = player(mc);
                player.teleportTo(level, .5, -60, 2.5, Set.of(), 180, 25);
                level.setBlockAndUpdate(POS, machine.block().defaultBlockState());
                player.getInventory().clearContent();
                player.getInventory().setItem(9, new ItemStack(item));
                player.getInventory().setItem(10, new ItemStack(Items.STONE));
            });
            case 1 -> server(mc, () -> {
                var level = mc.getSingleplayerServer().overworld();
                level.getBlockState(POS).useWithoutItem(level, player(mc),
                        new BlockHitResult(Vec3.atCenterOf(POS), Direction.UP, POS, false));
            });
            case 2 -> {
                require(mc.screen != null && ModularUI.of(mc.screen) != null, "No LDLib machine screen");
                require(slots(mc).size() == 37 && mc.player.containerMenu.slots.size() == 37, "Expected 37 slots");
                assertSlotPosition(mc, 0, left + 80, top + 37);
                for (int i = 0; i < 27; i++) {
                    assertSlotPosition(mc, i + 1, left + 8 + i % 9 * 18, top + 84 + i / 9 * 18);
                }
                for (int i = 0; i < 9; i++) {
                    assertSlotPosition(mc, i + 28, left + 8 + i * 18, top + 142);
                }
                if (machine == SingleSlotMachine.COLLECTOR) {
                    Screenshot.grab(mc.gameDirectory, "collector-empty.png", mc.getMainRenderTarget(), ignored -> {});
                }
                clickMenuSlot(mc, 2, "pick up stone from the second inventory cell");
                clickMenuSlot(mc, 0, "try to place stone in the test item slot");
            }
            case 3 -> {
                requireSingleSlotState(mc, machine, new SingleSlotState(false, false, true, 1), "stone must be rejected");
                clickMenuSlot(mc, 2, "put stone back");
                clickMenuSlot(mc, 1, "pick up test item from the first inventory cell");
                clickMenuSlot(mc, 0, "place test item in the machine");
            }
            case 4 -> {
                requireSingleSlotState(mc, machine, new SingleSlotState(true, false, false, 0), "test item must reach machine");
                org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 40, 40);
            }
            case 5 -> {
                Screenshot.grab(mc.gameDirectory, machine.name().toLowerCase(java.util.Locale.ROOT) + "-filled.png", mc.getMainRenderTarget(), ignored -> {});
                clickMenuSlot(mc, 0, "take test item from the machine", 1);
            }
            case 6 -> {
                requireSingleSlotState(mc, machine, new SingleSlotState(false, true, false, 0), "right-click must take test item");
                clickMenuSlot(mc, 1, "return test item to the first inventory cell");
            }
            case 7 -> {
                requireSingleSlotState(mc, machine, new SingleSlotState(false, false, false, 1), "test item must reach inventory");
                quickMove(mc, 1);
            }
            case 8 -> {
                requireSingleSlotState(mc, machine, new SingleSlotState(true, false, false, 0), "quick move into machine");
                quickMove(mc, 0);
            }
            case 9 -> {
                requireSingleSlotState(mc, machine, new SingleSlotState(false, false, false, 1), "quick move into inventory");
                click(mc, left - 8, top + 32, 0, "open frequency setup");
            }
            case 10 -> {
                require(mc.screen instanceof FrequencyScreen frequency && frequency.getMenu().hasParentMenu(),
                        "Frequency setup has no machine return path");
                PacketDistributor.sendToServer(SwitchGuisPacket.returnToParentMenu());
            }
            case 11 -> {
                require(mc.screen != null && ModularUI.of(mc.screen) != null && slots(mc).size() == 37,
                        "Frequency setup did not return to the native machine screen");
                assertSlotPosition(mc, 0, left + 80, top + 37);
                report(mc, "PASS: " + machine + " validated all 37 slot positions, mouse place/reject/take, "
                        + "two-way quick move and frequency return");
            }
            default -> throw new AssertionError("Unexpected single-slot machine step");
        }
    }

    private static void assertSlotPosition(Minecraft mc, int index, int x, int y) {
        var slot = slots(mc).stream().filter(element -> element.getSlot().index == index).findFirst().orElseThrow();
        require(slot.getPositionX() == x && slot.getPositionY() == y
                        && slot.getSizeWidth() == 16 && slot.getSizeHeight() == 16,
                "Slot " + index + " expected 16x16 at " + x + "," + y
                        + " but was at " + slot.getPositionX() + "," + slot.getPositionY());
    }

    private static void quickMove(Minecraft mc, int index) {
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, index, 0, ClickType.QUICK_MOVE,
                mc.player);
    }

    private enum SingleSlotMachine {
        IONIZER, COLLECTOR;

        net.minecraft.world.item.Item item() {
            return this == COLLECTOR ? ModItems.PERFECT_ELECTRO_CHIME_CRYSTAL.get() : ModItems.RAIN_CONDENSATE.get();
        }

        net.minecraft.world.level.block.Block block() {
            return this == COLLECTOR ? ModBlocks.LIGHTNING_COLLECTOR.get() : ModBlocks.ATMOSPHERIC_IONIZER.get();
        }

        ItemStack installed(net.minecraft.world.level.block.entity.BlockEntity host) {
            return switch (this) {
                case COLLECTOR -> ((LightningCollectorBlockEntity) host).getInstalledCrystal();
                case IONIZER -> ((AtmosphericIonizerBlockEntity) host).getInventory().getStackInSlot(0);
            };
        }
    }

    private record SingleSlotState(boolean inMachine, boolean carried, boolean carryingStone, int inInventory) {}

    private static void readSingleSlotState(Minecraft mc, SingleSlotMachine machine) {
        server(mc, () -> {
            var player = player(mc);
            var installed = machine.installed(player.level().getBlockEntity(POS));
            var item = machine.item();
            var carried = player.containerMenu.getCarried();
            singleSlotState = new SingleSlotState(installed.is(item), carried.is(item), carried.is(Items.STONE),
                    player.getInventory().countItem(item));
            require(installed.isEmpty() || installed.is(item), "Machine accepted an invalid item");
        });
    }

    private static void requireSingleSlotState(Minecraft mc, SingleSlotMachine machine, SingleSlotState expected,
            String action) {
        var item = machine.item();
        var carried = mc.player.containerMenu.getCarried();
        var local = new SingleSlotState(mc.player.containerMenu.getSlot(0).getItem().is(item),
                carried.is(item), carried.is(Items.STONE), mc.player.getInventory().countItem(item));
        require(expected.equals(singleSlotState) && expected.equals(local),
                action + " expected " + expected + ", server=" + singleSlotState + ", client=" + local);
        LOG.add(action);
    }

    private static net.minecraft.server.level.ServerPlayer player(Minecraft mc) {
        return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
    }

    private static MiningFactoryBlockEntity be(Minecraft mc) {
        return (MiningFactoryBlockEntity) mc.getSingleplayerServer().overworld().getBlockEntity(POS);
    }

    private static List<ItemSlot> slots(Minecraft mc) {
        return ModularUI.of(mc.screen).getAllElements().stream()
                .filter(ItemSlot.class::isInstance).map(ItemSlot.class::cast).toList();
    }

    private static int firstPlayerSlot(Minecraft mc) {
        // The 36 player slots come last; the first of them is the main inventory's top-left slot.
        return mc.player.containerMenu.slots.size() - 36;
    }

    /** A real left click on the element bound to the given menu slot, with the hover refreshed as a mouse would. */
    private static void clickMenuSlot(Minecraft mc, int menuIndex, String what) {
        clickMenuSlot(mc, menuIndex, what, 0);
    }

    private static void clickMenuSlot(Minecraft mc, int menuIndex, String what, int button) {
        var element = slots(mc).stream().filter(slot -> slot.getSlot().index == menuIndex).findFirst()
                .orElseThrow(() -> new AssertionError("No element for menu slot " + menuIndex));
        double x = element.getPositionX() + element.getSizeWidth() / 2.0;
        double y = element.getPositionY() + element.getSizeHeight() / 2.0;
        click(mc, x, y, button, what);
    }

    private static void click(Minecraft mc, double x, double y, int button, String what) {
        LOG.add("click " + what + " at " + x + "," + y);
        mc.screen.mouseMoved(x, y);
        ModularUI.of(mc.screen).refreshHoveredElement((float) x, (float) y);
        require(mc.screen.mouseClicked(x, y, button), "The click was not handled: " + what);
        mc.screen.mouseReleased(x, y, button);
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
        System.out.println("NATIVE_SLOTS_CLIENT " + result);
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("probe-result.txt"), result);
        } catch (Exception failure) {
            throw new RuntimeException(failure);
        }
        done = true;
        mc.stop();
    }
}
