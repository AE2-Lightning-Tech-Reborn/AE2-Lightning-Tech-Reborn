package com.moakiee.ae2lt.debug;

import com.moakiee.ae2lt.blockentity.MiningFactoryBlockEntity;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ProgressBar;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.machine.miningfactory.MiningFactoryInventory;
import appeng.api.orientation.RelativeSide;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Disposable-world probe using real menu opening, synchronization, and shift-click packets.
 * This replaces inventories between scenarios and must never be used for manual playtesting.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class MiningFactoryClientProbe {
    private static final BlockPos POS = new BlockPos(0, 100, 0);
    private static int phase;
    private static int ticks;
    private static boolean finished;
    private static boolean progressCaptured;
    private static volatile Throwable serverFailure;
    private static volatile FactoryState factoryState;

    private record FactoryState(int energy, int parallel, long lightning, MiningFactoryBlockEntity.Status status,
            boolean exporting, java.util.Set<RelativeSide> sides) {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.miningClientProbe") || finished) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (phase == 3 && !progressCaptured && mc.screen instanceof ModularUIContainerScreen screen
                && screen.getMenu().getModularUI().getAllElements().stream()
                        .filter(ProgressBar.class::isInstance).map(ProgressBar.class::cast)
                        .anyMatch(bar -> bar.getSizeWidth() == 51 && bar.getSizeHeight() == 10
                                && bar.getValue().intValue() > 0 && bar.getValue().intValue() < 51)) {
            capture("mining-factory-progress.png");
            progressCaptured = true;
        }
        ticks++;
        if (phase >= 3 && phase <= 10 && ticks % 40 == 20) {
            server(() -> {
                var host = (MiningFactoryBlockEntity) mc.getSingleplayerServer().overworld().getBlockEntity(POS);
                factoryState = new FactoryState(host.getEnergyStorage().getEnergyStored(),
                        host.getInstalledParallelCapacity(), host.getAvailableLightning(), host.getStatus(),
                        host.isAutoExportEnabled(), host.getAllowedOutputs());
            });
        }
        if (ticks % 40 != 0) return;
        try {
            if (serverFailure != null) throw new AssertionError("Server fixture failed", serverFailure);
            switch (phase) {
                case 0 -> server(() -> {
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var level = player.serverLevel();
                    level.setDayTime(6000);
                    level.setWeatherParameters(0, 6000, false, false);
                    for (int x = -4; x <= 4; x++) for (int z = -3; z <= 5; z++) {
                        level.setBlockAndUpdate(new BlockPos(x, 99, z), Blocks.SMOOTH_STONE.defaultBlockState());
                        for (int y = 100; y <= 104; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                    level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            new net.minecraft.world.phys.AABB(POS).inflate(16)).forEach(net.minecraft.world.entity.Entity::discard);
                    level.setBlockAndUpdate(POS, ModBlocks.MINING_FACTORY.get().defaultBlockState()
                            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,
                                    net.minecraft.core.Direction.SOUTH));
                    var host = (MiningFactoryBlockEntity) level.getBlockEntity(POS);
                    level.setBlockAndUpdate(POS.below(), appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                    level.setBlockAndUpdate(POS.west(), appeng.core.definitions.AEBlocks.DRIVE.block().defaultBlockState());
                    var cell = new ItemStack(ModItems.LIGHTNING_STORAGE_COMPONENT_II.get());
                    var lightning = appeng.api.storage.StorageCells.getCellInventory(cell, null);
                    lightning.insert(com.moakiee.ae2lt.me.key.LightningKey.HIGH_VOLTAGE, 1000,
                            appeng.api.config.Actionable.MODULATE, appeng.api.networking.security.IActionSource.ofMachine(host));
                    lightning.persist();
                    ((appeng.blockentity.storage.DriveBlockEntity) level.getBlockEntity(POS.west()))
                            .getInternalInventory().setItemDirect(0, cell);
                    host.getEnergyStorage().receiveEnergy(64 * 256, false);
                    player.getInventory().clearContent();
                    player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
                    player.getInventory().setItem(1, new ItemStack(Items.IRON_ORE, 64));
                    player.getInventory().setItem(2, new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(), 8));
                    player.setGameMode(GameType.SURVIVAL);
                    player.teleportTo(level, 0.5, 100, 3.5, java.util.Set.of(), 180, 15);
                });
                case 1 -> {
                    if (!(mc.level.getBlockEntity(POS) instanceof MiningFactoryBlockEntity)) {
                        require(ticks < 1200, "Timed out waiting for client chunk");
                        return;
                    }
                    capture("mining-factory-block.png");
                    server(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var level = player.serverLevel();
                        level.getBlockState(POS).useWithoutItem(level, player,
                                new BlockHitResult(Vec3.atCenterOf(POS), Direction.SOUTH, POS, false));
                    });
                }
                case 2 -> {
                    var menu = menu();
                    var sprite = mc.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                            .apply(com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds.MINING_BLOCK);
                    require(sprite.contents().name().equals(com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds.MINING_BLOCK),
                            "Block slot background is missing from the atlas");
                    capture("mining-factory-empty.png");
                    assertSlotPositions(mc);
                    for (int i : new int[] {2, 0}) {
                        mc.gameMode.handleInventoryMouseClick(menu.containerId, MiningFactoryInventory.SIZE + 27 + i,
                                0, ClickType.QUICK_MOVE, mc.player);
                    }
                    clickSlot(mc, MiningFactoryInventory.SIZE + 28);
                    clickSlot(mc, MiningFactoryInventory.INPUT);
                }
                case 3 -> {
                    var menu = menu();
                    require(progressCaptured, "No in-flight processing progress reached the client");
                    require(factoryState.lightning() == 999, "Batch lightning balance failed to synchronize");
                    require(menu.slots.get(0).getItem().isEmpty(), "Input shift-click/processing failed");
                    require(menu.slots.get(1).getItem().is(Items.DIAMOND_PICKAXE)
                            && menu.slots.get(1).getItem().getDamageValue() == 64, "Tool shift-click/durability sync failed");
                    require(menu.slots.get(2).getItem().is(Items.RAW_IRON)
                            && menu.slots.get(2).getItem().getCount() == 64, "Output synchronization failed");
                    require(factoryState.energy() == 0, "FE synchronization failed");
                    require(factoryState.parallel() == 2048 && menu.slots.get(MiningFactoryInventory.MATRIX).getItem().getCount() == 8,
                            "Matrix shift-click or parallel capacity sync failed");
                    capture("mining-factory-completed.png");
                    mc.gameMode.handleInventoryMouseClick(menu.containerId, 2, 0, ClickType.QUICK_MOVE, mc.player);
                    server(() -> {
                        var host = (MiningFactoryBlockEntity) mc.getSingleplayerServer().overworld().getBlockEntity(POS);
                        host.getInventory().setStackInSlot(0, new ItemStack(Items.IRON_ORE, 4096));
                    });
                }
                case 4 -> {
                    require(menu().getSlot(0).getItem().getCount() == 4096, "Large input count synchronization failed");
                    require(menu().slots.get(2).getItem().isEmpty(), "Output shift-click failed");
                    require(mc.player.getInventory().countItem(Items.RAW_IRON) == 64, "Output transfer lost or duplicated items");
                    require(mc.player.getInventory().countItem(Items.IRON_ORE) == 0, "Input leaked to the player");
                    require(factoryState.status() == MiningFactoryBlockEntity.Status.ENERGY, "Machine status synchronization failed");
                    capture("mining-factory-large-stack.png");
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var host = (MiningFactoryBlockEntity) level.getBlockEntity(POS);
                        host.getInventory().setStackInSlot(0, ItemStack.EMPTY);
                        host.getEnergyStorage().receiveEnergy(1_000_000, false);
                        host.getInventory().setItemDirect(2, new ItemStack(Items.RAW_IRON, 64));
                        level.setBlockAndUpdate(POS.south(), Blocks.CHEST.defaultBlockState());
                    });
                }
                case 5 -> {
                    require(!factoryState.exporting() && menu().slots.get(2).getItem().getCount() == 64,
                            "Auto export must initially be disabled");
                    clickToolbar(mc, 76);
                }
                case 6 -> {
                    require(factoryState.exporting() && menu().slots.get(2).getItem().getCount() == 64,
                            "Enabling export without selected sides must retain output");
                    clickToolbar(mc, 98);
                }
                case 7 -> clickOutputPage(mc, 42, 46);
                case 8 -> {
                    require(factoryState.sides().contains(RelativeSide.FRONT) && menu().getSlot(2).getItem().isEmpty(),
                            "Side selection did not export items");
                    capture("mining-factory-output-config.png");
                    clickOutputPage(mc, 78, 76);
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var target = (ChestBlockEntity) level.getBlockEntity(POS.south());
                        int count = 0;
                        for (int i = 0; i < target.getContainerSize(); i++) if (target.getItem(i).is(Items.RAW_IRON)) count += target.getItem(i).getCount();
                        require(count == 64, "Configured export lost or duplicated items");
                        require(((MiningFactoryBlockEntity) level.getBlockEntity(POS)).getInstalledMatrixCount() == 8,
                                "Auto export removed installed matrices");
                    });
                }
                case 9 -> {
                    require(factoryState.exporting() && factoryState.sides().isEmpty(), "Clear output sides failed");
                    require(mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0),
                            "Escape did not return from the output page");
                }
                case 10 -> {
                    assertSlotPositions(mc);
                    capture("mining-factory-auto-export.png");
                    report("PASS: native mining slots, processing progress, large stacks, and export to chest.");
                    finished = true;
                    mc.stop();
                }
                default -> throw new AssertionError("Unexpected phase");
            }
            phase++;
        } catch (Throwable error) {
            capture("mining-factory-failure-phase-" + phase + ".png");
            report("FAIL phase=" + phase + ": " + error);
            error.printStackTrace();
            finished = true;
            mc.stop();
        }
    }
    private static ModularUIContainerMenu menu() {
        var screen = Minecraft.getInstance().screen;
        require(screen instanceof ModularUIContainerScreen, "Expected native mining factory screen, got " + screen);
        return ((ModularUIContainerScreen) screen).getMenu();
    }

    private static java.util.List<ItemSlot> itemSlots() {
        return menu().getModularUI().getAllElements().stream()
                .filter(ItemSlot.class::isInstance).map(ItemSlot.class::cast).toList();
    }

    private static void assertSlotPositions(Minecraft mc) {
        int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2;
        int top = (mc.getWindow().getGuiScaledHeight() - 183) / 2;
        require(itemSlots().size() == 48 && menu().slots.size() == 48, "Expected 48 mining factory slots");
        assertPosition(0, left + 26, top + 23);
        assertPosition(1, left + 26, top + 59);
        for (int i = 0; i < 9; i++) assertPosition(i + 2, left + 98 + i % 3 * 18, top + 23 + i / 3 * 18);
        assertPosition(11, left + 62, top + 59);
        for (int i = 0; i < 36; i++) {
            assertPosition(i + 12, left + 8 + i % 9 * 18, top + (i < 27 ? 99 + i / 9 * 18 : 157));
        }
    }

    private static ItemSlot itemSlot(int index) {
        return itemSlots().stream().filter(element -> element.getSlot().index == index).findFirst().orElseThrow();
    }

    private static void assertPosition(int index, int x, int y) {
        var slot = itemSlot(index);
        require(slot.getPositionX() == x && slot.getPositionY() == y
                && slot.getSizeWidth() == 16 && slot.getSizeHeight() == 16,
                "Wrong layout for slot " + index + " at " + slot.getPositionX() + "," + slot.getPositionY());
    }

    private static void clickSlot(Minecraft mc, int index) {
        var slot = itemSlot(index);
        click(mc, slot.getPositionX() + 8, slot.getPositionY() + 8);
    }

    private static void clickToolbar(Minecraft mc, int y) {
        click(mc, (mc.getWindow().getGuiScaledWidth() - 176) / 2 - 8,
                (mc.getWindow().getGuiScaledHeight() - 183) / 2 + y);
    }

    private static void clickOutputPage(Minecraft mc, int x, int y) {
        click(mc, (mc.getWindow().getGuiScaledWidth() - 93) / 2 + x,
                (mc.getWindow().getGuiScaledHeight() - 92) / 2 + y);
    }

    private static void click(Minecraft mc, double x, double y) {
        mc.screen.mouseMoved(x, y);
        ModularUI.of(mc.screen).refreshHoveredElement((float) x, (float) y);
        require(mc.screen.mouseClicked(x, y, 0), "Click was not handled at " + x + "," + y);
        mc.screen.mouseReleased(x, y, 0);
    }
    private static void server(Runnable action) {
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try { action.run(); } catch (Throwable error) { serverFailure = error; }
        });
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static void capture(String name) {
        var mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), text -> {});
    }
    private static void report(String text) {
        System.out.println("MINING_CLIENT_PROBE " + text);
        try { Files.writeString(Minecraft.getInstance().gameDirectory.toPath().resolve("mining-client-probe.txt"), text + "\n"); }
        catch (Exception error) { error.printStackTrace(); }
    }
}
