package com.moakiee.ae2lt.debug;

import com.moakiee.ae2lt.registry.ModBlocks;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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

/**
 * Opt-in, branch-independent: opens each machine as a player would and writes, for every menu slot that is not the
 * player's own, which items it accepts and its stack limit. The same probe runs on main (AE2 menus) and on the LDLib
 * branch, so the slot rules can be compared line by line. Never shipped.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class SlotRulesClientProbe {
    private static final BlockPos POS = new BlockPos(0, -60, 0);
    private static final String[] NAMES = {"tesla_coil", "atmospheric_ionizer", "lightning_collector",
            "lightning_assembly_chamber", "lightning_simulation_chamber", "mining_factory", "crystal_catalyzer",
            "pigmee_crystal_catalyzer", "overload_processing_factory", "overloaded_io_port",
            "pigmee_molecular_assembler", "overloaded_interface"};
    private static final List<Supplier<Block>> MACHINES = List.of(
            () -> ModBlocks.TESLA_COIL.get(), () -> ModBlocks.ATMOSPHERIC_IONIZER.get(),
            () -> ModBlocks.LIGHTNING_COLLECTOR.get(), () -> ModBlocks.LIGHTNING_ASSEMBLY_CHAMBER.get(),
            () -> ModBlocks.LIGHTNING_SIMULATION_CHAMBER.get(), () -> ModBlocks.MINING_FACTORY.get(),
            () -> ModBlocks.CRYSTAL_CATALYZER.get(), () -> ModBlocks.PIGMEE_CRYSTAL_CATALYZER.get(),
            () -> ModBlocks.OVERLOAD_PROCESSING_FACTORY.get(), () -> ModBlocks.OVERLOADED_IO_PORT.get(),
            () -> ModBlocks.PIGMEE_MOLECULAR_ASSEMBLER.get(), () -> ModBlocks.OVERLOADED_INTERFACE.get());
    private static boolean started, done;
    private static int ticks, step, machine, waited;
    private static volatile Throwable serverFailure;
    private static final List<String> OUT = new ArrayList<>();

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.slotRulesProbe") || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!started) {
                if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                        || mc.getOverlay() != null) return;
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(4);
                mc.getWindow().setWindowed(1000, 800);
                mc.resizeDisplay();
                started = true;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("SlotRules-" + System.currentTimeMillis(),
                        new LevelSettings("Slot rules", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, rules,
                                WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
                return;
            }
            if (++ticks > 6000) throw new AssertionError("Client validation timed out");
            if (serverFailure != null) throw new AssertionError("Server fixture", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null || ticks % 10 != 0) return;
            if (machine == MACHINES.size()) {
                finish(mc);
                return;
            }
            switch (step) {
                case 0 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.teleportTo(level, .5, -60, 2.5, Set.of(), 180, 25);
                    level.setBlockAndUpdate(POS, MACHINES.get(machine).get().defaultBlockState());
                });
                case 1 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    level.getBlockState(POS).useWithoutItem(level, player,
                            new BlockHitResult(Vec3.atCenterOf(POS), Direction.UP, POS, false));
                });
                case 2 -> {
                    // Native menus take a few more ticks than AE2's to arrive; wait for the screen.
                    if (mc.screen == null && ++waited < 30) return;
                    waited = 0;
                    require(mc.screen != null, "No GUI opened for " + NAMES[machine]);
                    dump(mc);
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
            OUT.add("FAIL machine=" + machine + " step=" + step + ": " + failure);
            finish(mc);
        }
    }

    /** One line per non-player menu slot: its accepted items (a stable signature) and its stack limit. */
    private static void dump(Minecraft mc) {
        var menu = mc.player.containerMenu;
        var inventory = mc.player.getInventory();
        List<ItemStack> samples = new ArrayList<>();
        for (Map.Entry<net.minecraft.resources.ResourceKey<Item>, Item> entry : BuiltInRegistries.ITEM.entrySet()) {
            var id = entry.getKey().location();
            String ns = id.getNamespace();
            boolean sample = ns.equals("ae2lt") || ns.equals("ae2")
                    || id.toString().matches("minecraft:(stone|iron_ore|diamond_pickaxe|water_bucket|redstone|ender_pearl"
                    + "|iron_ingot|diamond|bucket|netherite_pickaxe|iron_block)");
            if (sample && entry.getValue() != net.minecraft.world.item.Items.AIR) {
                samples.add(new ItemStack(entry.getValue()));
            }
        }
        samples.sort((a, b) -> BuiltInRegistries.ITEM.getKey(a.getItem()).compareTo(BuiltInRegistries.ITEM.getKey(b.getItem())));
        var lines = new TreeMap<String, Integer>();
        int total = 0;
        for (var slot : menu.slots) {
            if (slot.container == inventory) {
                continue;
            }
            total++;
            var accepted = new StringBuilder();
            int count = 0;
            for (var stack : samples) {
                if (slot.mayPlace(stack)) {
                    accepted.append(BuiltInRegistries.ITEM.getKey(stack.getItem())).append(',');
                    count++;
                }
            }
            String signature = "accepts=" + count + "/" + samples.size() + " hash=" + Integer.toHexString(accepted.toString().hashCode())
                    + " max=" + slot.getMaxStackSize() + " pickup=" + slot.mayPickup(mc.player);
            if (count >= samples.size() - 3 && count < samples.size()) {
                var rejected = new StringBuilder();
                for (var stack : samples) {
                    if (!slot.mayPlace(stack)) {
                        rejected.append(BuiltInRegistries.ITEM.getKey(stack.getItem())).append(' ');
                    }
                }
                signature += " REJECTS=[" + rejected.toString().trim() + "]";
            }
            lines.merge(signature, 1, Integer::sum);
        }
        OUT.add("## " + NAMES[machine] + " menuSlots=" + menu.slots.size() + " nonPlayerSlots=" + total);
        lines.forEach((signature, n) -> OUT.add("  " + n + " x " + signature));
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

    private static void finish(Minecraft mc) {
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("slot-rules-"
                    + System.getProperty("ae2lt.visualsPrefix", "x") + ".txt"), String.join("\n", OUT) + "\n");
        } catch (Exception failure) {
            throw new RuntimeException(failure);
        }
        System.out.println("SLOT_RULES_CLIENT done lines=" + OUT.size());
        done = true;
        mc.stop();
    }
}
