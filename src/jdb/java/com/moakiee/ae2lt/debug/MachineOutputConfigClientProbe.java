package com.moakiee.ae2lt.debug;

import appeng.api.orientation.RelativeSide;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ProgressBar;
import com.moakiee.ae2lt.blockentity.CrystalCatalyzerBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadProcessingFactoryBlockEntity;
import com.moakiee.ae2lt.registry.ModBlocks;
import java.nio.file.Files;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Client regression for the native fluid slots and output pages, in a disposable world. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class MachineOutputConfigClientProbe {
    private static final BlockPos POS = new BlockPos(0, -60, 0);
    private static final String[] NAMES = {"catalyzer", "pigmee-catalyzer", "overload-factory"};
    private static final RelativeSide[] SIDES = {
            RelativeSide.FRONT, RelativeSide.BACK, RelativeSide.TOP,
            RelativeSide.RIGHT, RelativeSide.BOTTOM, RelativeSide.LEFT
    };
    private static final int[][] SIDE_BUTTONS = {{42, 46}, {62, 68}, {42, 24}, {22, 46}, {42, 68}, {62, 46}};
    private static boolean started, done;
    private static int ticks, machine, step;
    private static volatile Throwable serverFailure;
    private static volatile TankState state;

    private record TankState(int amount, boolean exporting, Set<RelativeSide> sides,
            ItemStack carried, int filledBuckets) {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.machineOutputClientProbe") || done) return;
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
                mc.createWorldOpenFlows().createFreshLevel("NativeFluid-" + System.currentTimeMillis(),
                        new LevelSettings("Native fluid validation", GameType.SURVIVAL, false,
                                Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
                return;
            }
            if (++ticks > 2400) throw new AssertionError("Client validation timed out");
            if (serverFailure != null) throw new AssertionError("Server fixture", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null) return;
            if (machine == NAMES.length) {
                report(mc, "PASS: all three native menus, slot layouts, item pickup, bucket interactions, six output sides, clear and return");
                return;
            }
            if (step >= 3 && ticks % 20 == 10) server(mc, () -> readState(mc));
            if (ticks % 20 != 0) return;
            tickMachine(mc);
            step++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            report(mc, "FAIL machine=" + machine + " step=" + step + ": " + failure);
        }
    }

    private static void tickMachine(Minecraft mc) {
        boolean factory = machine == 2;
        boolean pigmee = machine == 1;
        int startingFluid = factory ? 255_000 : 0;
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        int left = (width - 176) / 2;
        int top = (height - (factory ? 178 : 190)) / 2;
        int tankX = left + (factory ? 17 : 34);
        int tankY = top + (factory ? 50 : 44);
        int pageX = (width - 93) / 2;
        int pageY = (height - 92) / 2;
        switch (step) {
            case 0 -> server(mc, () -> {
                var player = player(mc);
                var level = player.serverLevel();
                player.teleportTo(.5, -60, 2.5);
                var block = switch (machine) {
                    case 0 -> ModBlocks.CRYSTAL_CATALYZER.get();
                    case 1 -> ModBlocks.PIGMEE_CRYSTAL_CATALYZER.get();
                    default -> ModBlocks.OVERLOAD_PROCESSING_FACTORY.get();
                };
                level.setBlockAndUpdate(POS, block.defaultBlockState());
                player.getInventory().clearContent();
                player.getInventory().selected = 0;
                if (level.getBlockEntity(POS) instanceof CrystalCatalyzerBlockEntity host) {
                    host.getInventory().setItemDirect(2, new ItemStack(Items.DIAMOND, pigmee ? 16 : 129));
                } else if (level.getBlockEntity(POS) instanceof OverloadProcessingFactoryBlockEntity host) {
                    host.getInventory().setItemDirect(0, new ItemStack(Items.IRON_INGOT, 16));
                    host.getFluidHandlerCapability(Direction.UP).fill(
                            new net.neoforged.neoforge.fluids.FluidStack(
                                    net.minecraft.world.level.material.Fluids.WATER, startingFluid),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                    host.getInventory().setItemDirect(10, new ItemStack(Items.DIAMOND, 129));
                }
            });
            case 1 -> server(mc, () -> {
                var player = player(mc);
                var level = player.serverLevel();
                level.getBlockState(POS).useWithoutItem(level, player,
                        new BlockHitResult(Vec3.atCenterOf(POS), Direction.UP, POS, false));
                player.containerMenu.setCarried(new ItemStack(pigmee ? Items.LAVA_BUCKET : Items.WATER_BUCKET));
                player.containerMenu.broadcastChanges();
            });
            case 2 -> {
                require(mc.screen instanceof ModularUIContainerScreen, "Native screen did not open");
                require(mc.player.containerMenu.slots.size() == (factory ? 51 : pigmee ? 38 : 40),
                        "Unexpected slot count");
                assertPosition(mc, 0, left + (factory ? 29 : 56), top + (factory ? 24 : 30));
                assertPosition(mc, factory ? 9 : pigmee ? 1 : 2,
                        left + (factory ? 118 : 117), top + (factory ? 42 : 30));
                click(mc, tankX, tankY, 1);
            }
            case 3 -> {
                if (pigmee) {
                    require(state.amount() == 0 && state.carried().is(Items.LAVA_BUCKET), "Pigmee accepted lava");
                    carry(mc, new ItemStack(Items.WATER_BUCKET));
                } else {
                    require(state.amount() == startingFluid + 1000 && state.carried().is(Items.BUCKET), "Water insertion failed");
                }
            }
            case 4 -> {
                if (pigmee) click(mc, tankX, tankY, 1);
            }
            case 5 -> {
                require(state.amount() == startingFluid + 1000 && mc.player.containerMenu.getCarried().is(Items.BUCKET),
                        "Water fill did not synchronize");
                require(ModularUI.of(mc.screen).getAllElements().stream()
                        .filter(ProgressBar.class::isInstance).map(ProgressBar.class::cast)
                        .anyMatch(bar -> bar.getSizeWidth() == 16 && bar.getSizeHeight() == (factory ? 54 : 53)
                                && bar.getValue().intValue() > 0), "Fluid fill was not rendered");
                shot(mc, "filled");
                carry(mc, new ItemStack(Items.BUCKET, 4));
            }
            case 6 -> click(mc, tankX, tankY, 0);
            case 7 -> {
                require(state.amount() == startingFluid && state.carried().is(Items.BUCKET) && state.carried().getCount() == 3
                                && state.filledBuckets() == 1 && mc.player.getInventory().countItem(Items.WATER_BUCKET) == 1,
                        "Extraction did not preserve both remaining empty buckets and the filled bucket");
                carry(mc, factory ? new ItemStack(Items.LAVA_BUCKET) : ItemStack.EMPTY);
            }
            case 8 -> {
                if (factory) click(mc, left + 159, tankY, 1);
            }
            case 9 -> {
                if (factory) {
                    require(state.amount() == startingFluid && state.carried().is(Items.BUCKET), "Output tank insertion failed");
                    click(mc, left + 159, tankY, 0);
                }
            }
            case 10 -> {
                if (factory) require(state.carried().is(Items.LAVA_BUCKET), "Output tank extraction failed");
                carry(mc, ItemStack.EMPTY);
                click(mc, left - 8, top + (pigmee ? 32 : factory ? 76 : 54), 0);
            }
            case 11 -> {
                require(state.exporting(), "Auto-export button failed");
                click(mc, left - 8, top + (pigmee ? 54 : factory ? 98 : 76), 0);
            }
            case 12 -> {
                require(slots(mc).stream().noneMatch(slot -> slot.getParent().isVisible()), "Main slots visible on output page");
                shot(mc, "output");
                for (var button : SIDE_BUTTONS) click(mc, pageX + button[0], pageY + button[1], 0);
            }
            case 13 -> {
                require(state.sides().equals(Set.of(SIDES)), "Output sides did not synchronize: " + state.sides());
                click(mc, pageX + 78, pageY + 76, 0);
            }
            case 14 -> {
                require(state.sides().isEmpty(), "Clear output sides failed");
                require(mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0), "Escape was not handled");
            }
            case 15 -> {
                require(slots(mc).stream().allMatch(slot -> slot.getParent().isVisible()), "Main slots not restored");
                assertPosition(mc, 0, left + (factory ? 29 : 56), top + (factory ? 24 : 30));
                click(mc, left + (factory ? 126 : 125), top + (factory ? 50 : 38), 1);
            }
            case 16 -> {
                int expected = pigmee ? 8 : 64;
                var output = mc.player.containerMenu.getSlot(factory ? 9 : pigmee ? 1 : 2);
                require(state.carried().is(Items.DIAMOND) && state.carried().getCount() == expected
                                && output.getItem().getCount() == (pigmee ? 8 : 65),
                        "Right-click pickup did not split the output stack");
                mc.player.closeContainer();
                machine++;
                step = -1;
            }
            default -> throw new AssertionError("Unexpected step " + step);
        }
    }

    private static void readState(Minecraft mc) {
        var player = player(mc);
        var host = player.level().getBlockEntity(POS);
        var carried = player.containerMenu.getCarried().copy();
        int filled = player.getInventory().countItem(Items.WATER_BUCKET);
        if (host instanceof CrystalCatalyzerBlockEntity crystal) {
            state = new TankState(crystal.getFluid().getAmount(), crystal.isAutoExportEnabled(),
                    crystal.getAllowedOutputs(), carried, filled);
        } else if (host instanceof OverloadProcessingFactoryBlockEntity factory) {
            state = new TankState(factory.getInputFluid().getAmount(), factory.isAutoExportEnabled(),
                    factory.getAllowedOutputs(), carried, filled);
        }
    }

    private static java.util.List<ItemSlot> slots(Minecraft mc) {
        return ModularUI.of(mc.screen).getAllElements().stream()
                .filter(ItemSlot.class::isInstance).map(ItemSlot.class::cast).toList();
    }

    private static void assertPosition(Minecraft mc, int index, int x, int y) {
        var slot = slots(mc).stream().filter(element -> element.getSlot().index == index).findFirst().orElseThrow();
        require(slot.getPositionX() == x && slot.getPositionY() == y
                && slot.getSizeWidth() == 16 && slot.getSizeHeight() == 16, "Wrong slot position: " + index);
    }

    private static void click(Minecraft mc, int x, int y, int button) {
        mc.screen.mouseMoved(x, y);
        ModularUI.of(mc.screen).refreshHoveredElement(x, y);
        require(mc.screen.mouseClicked(x, y, button), "Click not handled at " + x + "," + y);
        mc.screen.mouseReleased(x, y, button);
    }

    private static void carry(Minecraft mc, ItemStack stack) {
        server(mc, () -> {
            var menu = player(mc).containerMenu;
            menu.setCarried(stack);
            menu.broadcastChanges();
        });
    }

    private static net.minecraft.server.level.ServerPlayer player(Minecraft mc) {
        return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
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

    private static void shot(Minecraft mc, String stage) {
        Screenshot.grab(mc.gameDirectory, NAMES[machine] + "-native-" + stage + ".png",
                mc.getMainRenderTarget(), ignored -> {});
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void report(Minecraft mc, String result) {
        System.out.println("MACHINE_OUTPUT_CLIENT " + result);
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("probe-result.txt"), result);
        } catch (Exception failure) {
            throw new RuntimeException(failure);
        }
        done = true;
        mc.stop();
    }
}
