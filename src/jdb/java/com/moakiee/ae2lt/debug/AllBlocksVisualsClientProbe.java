package com.moakiee.ae2lt.debug;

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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Opt-in, branch-independent: right-clicks every ae2lt block entity block, screenshots whichever GUI opens and
 * records which blocks opened one, so the same run on main and on the LDLib branch can be compared per block.
 * File names come from {@code -Dae2lt.visualsPrefix}. Never shipped.
 */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class AllBlocksVisualsClientProbe {
    private static final BlockPos POS = new BlockPos(0, -60, 0);
    private static final List<Block> BLOCKS = new ArrayList<>();
    private static final List<String> OUT = new ArrayList<>();
    private static boolean started, done;
    private static int ticks, step, index, waited;
    private static volatile Throwable serverFailure;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.allBlocksProbe") || done) return;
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
                BuiltInRegistries.BLOCK.entrySet().stream()
                        .filter(entry -> entry.getKey().location().getNamespace().equals("ae2lt")
                                && entry.getValue() instanceof EntityBlock)
                        .filter(entry -> System.getProperty("ae2lt.onlyBlocks") == null
                                || List.of(System.getProperty("ae2lt.onlyBlocks").split(","))
                                        .contains(entry.getKey().location().getPath()))
                        .sorted((a, b) -> a.getKey().location().compareTo(b.getKey().location()))
                        .forEach(entry -> BLOCKS.add(entry.getValue()));
                started = true;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("AllBlocks-" + System.currentTimeMillis(),
                        new LevelSettings("All blocks", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, rules,
                                WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
                return;
            }
            if (++ticks > 20000) throw new AssertionError("Client validation timed out");
            if (serverFailure != null) throw new AssertionError("Server fixture", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null || ticks % 10 != 0) return;
            if (index == BLOCKS.size()) {
                finish(mc);
                return;
            }
            var block = BLOCKS.get(index);
            String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
            switch (step) {
                case 0 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.teleportTo(level, .5, -60, 2.5, Set.of(), 180, 25);
                    level.setBlockAndUpdate(POS, block.defaultBlockState());
                });
                case 1 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    level.getBlockState(POS).useWithoutItem(level, player,
                            new BlockHitResult(Vec3.atCenterOf(POS), Direction.UP, POS, false));
                });
                case 2 -> {
                    if (mc.screen == null && ++waited < 8) return;
                    waited = 0;
                    if (mc.screen == null) {
                        OUT.add(name + " none");
                        index++;
                        step = -1;
                    } else {
                        // Park the pointer in a corner so nothing is hovered and no tooltip is drawn.
                        mc.screen.mouseMoved(1.0D, 1.0D);
                    }
                }
                case 3 -> {
                    Screenshot.grab(mc.gameDirectory, System.getProperty("ae2lt.visualsPrefix", "v") + "-" + name + ".png",
                            mc.getMainRenderTarget(), ignored -> {});
                    var help = new StringBuilder();
                    for (var child : mc.screen.children()) {
                        if (child instanceof appeng.client.gui.widgets.OpenGuideButton button) {
                            help.append(" help[visible=").append(button.visible).append(" x=").append(button.getX())
                                    .append(" y=").append(button.getY()).append(" w=").append(button.getWidth()).append("]");
                        }
                    }
                    OUT.add(name + " gui=" + mc.screen.getClass().getSimpleName() + help);
                }
                case 4 -> {
                    mc.player.closeContainer();
                    mc.setScreen(null);
                    index++;
                    step = -1;
                }
                default -> throw new AssertionError("Unexpected step");
            }
            step++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            OUT.add("FAIL index=" + index + " step=" + step + ": " + failure);
            finish(mc);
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

    private static void finish(Minecraft mc) {
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("opened-"
                    + System.getProperty("ae2lt.visualsPrefix", "v") + ".txt"), String.join("\n", OUT) + "\n");
        } catch (Exception failure) {
            throw new RuntimeException(failure);
        }
        System.out.println("ALL_BLOCKS_CLIENT done blocks=" + BLOCKS.size());
        done = true;
        mc.stop();
    }
}
