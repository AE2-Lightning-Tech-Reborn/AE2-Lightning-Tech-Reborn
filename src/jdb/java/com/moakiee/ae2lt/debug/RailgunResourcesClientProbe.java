package com.moakiee.ae2lt.debug;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.StorageCells;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.audio.OggAudioStream;
import com.moakiee.ae2lt.client.railgun.RailgunArcRenderer;
import com.moakiee.ae2lt.client.railgun.RailgunBeamRenderClient;
import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.logic.railgun.RailgunBinding;
import com.moakiee.ae2lt.logic.railgun.RailgunEnergyBuffer;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundSourceEvent;
import net.minecraftforge.client.event.sound.PlayStreamingSourceEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/** Native use/release and beam input, OpenAL source events and resource reload in a new QA world. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class RailgunResourcesClientProbe {
    private static final BlockPos ACCESS_POINT = new BlockPos(4, 100, 4);
    private static final Set<String> PLAYED = ConcurrentHashMap.newKeySet();
    private static int ticks;
    private static int phase;
    private static int waiting;
    private static int decoded;
    private static boolean done;
    private static volatile boolean ready;
    private static volatile Throwable serverFailure;
    private static CompletableFuture<Void> reload;

    @SubscribeEvent
    public static void sound(PlaySoundSourceEvent event) {
        record(event.getSound().getLocation());
    }

    @SubscribeEvent
    public static void stream(PlayStreamingSourceEvent event) {
        record(event.getSound().getLocation());
    }

    private static void record(ResourceLocation id) {
        if (Boolean.getBoolean("ae2lt.railgunResourcesProbe") && id.getNamespace().equals("ae2lt")) {
            PLAYED.add(id.getPath());
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done
                || !Boolean.getBoolean("ae2lt.railgunResourcesProbe")) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        try {
            require(++ticks < 1200, "Railgun probe timed out at phase " + phase);
            if (serverFailure != null) throw new AssertionError("Railgun fixture failed", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null || ticks < 100) return;
            if (ticks % 20 == 0 && phase >= 3) {
                System.out.println("RAILGUN_RESOURCE_PROGRESS phase=" + phase + " clientUse="
                        + ModDataComponents.RAILGUN_CHARGE_TICKS.getOrDefault(mc.player.getUseItem(), 0L)
                        + " clientHeld=" + ModDataComponents.RAILGUN_CHARGE_TICKS.getOrDefault(mc.player.getMainHandItem(), 0L)
                        + " usingTicks=" + mc.player.getTicksUsingItem() + " sounds=" + PLAYED);
                server(() -> {
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    System.out.println("RAILGUN_RESOURCE_SERVER charge="
                            + ModDataComponents.RAILGUN_CHARGE_TICKS.getOrDefault(player.getUseItem(), 0L)
                            + " using=" + player.isUsingItem());
                });
            }
            if (waiting-- > 0) return;
            switch (phase) {
                case 0 -> {
                    server(RailgunResourcesClientProbe::fixture);
                    waiting = 40;
                }
                case 1 -> {
                    if (!ready || mc.screen != null || !mc.player.getMainHandItem().is(ModItems.ELECTROMAGNETIC_RAILGUN.get())) return;
                    reload = mc.reloadResourcePacks();
                }
                case 2 -> {
                    if (!reload.isDone() || mc.getOverlay() != null) return;
                    reload.join();
                    validateResources(mc);
                    PLAYED.clear();
                    mc.options.keyUse.setDown(true);
                    mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                    waiting = RailgunDefaults.CHARGE_TICKS_TIER3 + 15;
                }
                case 3 -> {
                    require(mc.player.isUsingItem(), "Native right-use must keep charging");
                    require(ModDataComponents.RAILGUN_CHARGE_TICKS.getOrDefault(mc.player.getUseItem(), 0L)
                            >= RailgunDefaults.CHARGE_TICKS_TIER3, "Maximum charge must synchronize to client, use="
                                    + ModDataComponents.RAILGUN_CHARGE_TICKS.getOrDefault(mc.player.getUseItem(), 0L)
                                    + " held=" + ModDataComponents.RAILGUN_CHARGE_TICKS.getOrDefault(mc.player.getMainHandItem(), 0L)
                                    + " ticks=" + mc.player.getTicksUsingItem() + " sounds=" + PLAYED);
                    requireSounds("railgun.charge.ramp", "railgun.charge.loop", "railgun.charge.tier");
                    require(!((java.util.Map<?, ?>) field(Class.forName(
                            "com.moakiee.ae2lt.client.railgun.RailgunChargeRenderer"), "LAST_SPARK_TICK")).isEmpty(),
                            "Charge renderer must emit its high-tier sparks");
                    capture(mc, "railgun-charge.png");
                    mc.options.keyUse.setDown(false);
                    mc.gameMode.releaseUsingItem(mc.player);
                }
                case 4 -> {
                    if (((List<?>) field(RailgunArcRenderer.class, "ACTIVE_SHOTS")).isEmpty()) return;
                    capture(mc, "railgun-fire.png");
                    waiting = 40;
                }
                case 5 -> {
                    // Check the asynchronous audio source after the existing post-shot observation window.
                    requireSounds("railgun.fire.max");
                    mc.options.keyAttack.setDown(true);
                    waiting = 25;
                }
                case 6 -> {
                    require(RailgunBeamRenderClient.isLocalFiring(), "Server must acknowledge native beam input");
                    requireSounds("railgun.beam.start", "railgun.beam.loop");
                    capture(mc, "railgun-beam.png");
                    mc.options.keyAttack.setDown(false);
                    waiting = 20;
                }
                case 7 -> {
                    require(!RailgunBeamRenderClient.isLocalFiring(), "Releasing attack must stop the beam");
                    finish("PASS: resource reload; " + decoded + " OGG alternatives decoded; native charge/release and beam packets; OpenAL sources "
                            + PLAYED.stream().sorted().toList() + "; charge, shot and beam screenshots.");
                }
            }
            phase++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            finish("FAIL: phase=" + phase + " " + failure);
        }
    }

    private static void validateResources(Minecraft mc) throws Exception {
        for (var entry : ModSounds.SOUND_EVENTS.getEntries()) {
            var sound = mc.getSoundManager().getSoundEvent(entry.getId());
            require(sound != null && sound.getWeight() > 0, "Reloaded sound missing " + entry.getId());
        }
        try (var reader = mc.getResourceManager().getResourceOrThrow(new ResourceLocation("ae2lt", "sounds.json")).openAsReader()) {
            var sounds = JsonParser.parseReader(reader).getAsJsonObject();
            for (var entry : sounds.entrySet()) {
                for (var alternative : entry.getValue().getAsJsonObject().getAsJsonArray("sounds")) {
                    decodeAlternative(mc, alternative, new java.util.HashSet<>());
                }
            }
        }
    }

    private static void decodeAlternative(Minecraft mc, com.google.gson.JsonElement alternative,
            Set<ResourceLocation> resolvingEvents) throws Exception {
        var object = alternative.isJsonObject() ? alternative.getAsJsonObject() : null;
        var name = new ResourceLocation(object == null ? alternative.getAsString() : object.get("name").getAsString());
        if (object != null && object.has("type") && object.get("type").getAsString().equals("event")) {
            require(resolvingEvents.add(name), "Cyclic sound event reference " + name);
            var definition = new ResourceLocation(name.getNamespace(), "sounds.json");
            var alternatives = new java.util.ArrayList<com.google.gson.JsonElement>();
            // SoundManager merges sounds.json across packs, including partial vanilla overrides.
            for (var resource : mc.getResourceManager().getResourceStack(definition)) {
                try (var reader = resource.openAsReader()) {
                    var sounds = JsonParser.parseReader(reader).getAsJsonObject();
                    if (!sounds.has(name.getPath())) continue;
                    var event = sounds.getAsJsonObject(name.getPath());
                    if (event.has("replace") && event.get("replace").getAsBoolean()) alternatives.clear();
                    for (var nested : event.getAsJsonArray("sounds")) alternatives.add(nested);
                }
            }
            require(!alternatives.isEmpty(), "Missing referenced sound event " + name);
            for (var nested : alternatives) decodeAlternative(mc, nested, resolvingEvents);
            resolvingEvents.remove(name);
            return;
        }
        var location = new ResourceLocation(name.getNamespace(), "sounds/" + name.getPath() + ".ogg");
        try (var input = mc.getResourceManager().getResourceOrThrow(location).open();
                var audio = new OggAudioStream(input)) {
            require(audio.getFormat().getSampleRate() > 0 && audio.read(4096).hasRemaining(),
                    "Reloaded OGG must decode " + location);
            decoded++;
        }
    }

    private static void fixture() {
        var mc = Minecraft.getInstance();
        ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        var level = player.serverLevel();
        for (var pos : BlockPos.betweenClosed(-8, 99, -5, 8, 106, 14)) {
            level.setBlockAndUpdate(pos, pos.getY() == 99 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        for (var pos : BlockPos.betweenClosed(-3, 100, 12, 3, 105, 12)) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        level.setBlockAndUpdate(ACCESS_POINT, AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
        level.setBlockAndUpdate(ACCESS_POINT.south(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(ACCESS_POINT.south().east(), AEBlocks.DRIVE.block().defaultBlockState());
        var cell = new ItemStack(ModItems.LIGHTNING_STORAGE_COMPONENT_V.get());
        var inventory = StorageCells.getCellInventory(cell, null);
        inventory.insert(LightningKey.HIGH_VOLTAGE, 1_000_000, Actionable.MODULATE, IActionSource.empty());
        inventory.insert(LightningKey.EXTREME_HIGH_VOLTAGE, 100_000, Actionable.MODULATE, IActionSource.empty());
        inventory.persist();
        ((DriveBlockEntity) level.getBlockEntity(ACCESS_POINT.south().east())).getInternalInventory().setItemDirect(0, cell);
        player.getInventory().clearContent();
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(level, .5, 100, .5, Set.of(), 0, 0);
        var gun = new ItemStack(ModItems.ELECTROMAGNETIC_RAILGUN.get());
        RailgunStructuralCore.setCore(gun, new ItemStack(ModItems.ULTIMATE_OVERLOAD_CORE.get()));
        require(RailgunModuleStorage.INSTANCE.installOne(gun, new ItemStack(ModItems.ENERGY_MODULE_T3.get())), "Energy module fixture");
        require(RailgunModuleStorage.INSTANCE.installOne(gun, new ItemStack(ModItems.RAILGUN_MODULE_CORE.get())), "Railgun core fixture");
        RailgunEnergyBuffer.write(gun, 200_000_000L);
        RailgunBinding.bind(gun, GlobalPos.of(level.dimension(), ACCESS_POINT));
        player.getInventory().selected = 0;
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        ready = true;
    }

    private static void server(Runnable action) {
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try {
                action.run();
            } catch (Throwable failure) {
                serverFailure = failure;
            }
        });
    }

    private static Object field(Class<?> type, String name) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static void requireSounds(String... sounds) {
        for (var sound : sounds) require(PLAYED.contains(sound), "No OpenAL source for " + sound + ", received " + PLAYED);
    }

    private static void capture(Minecraft mc, String name) throws Exception {
        Files.createDirectories(Path.of("screenshots"));
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(Path.of("screenshots", name));
        }
    }

    private static void finish(String result) {
        var mc = Minecraft.getInstance();
        try {
            Files.writeString(Path.of("railgun-resources-result.txt"), result + "\n");
        } catch (java.io.IOException failure) {
            failure.printStackTrace();
        }
        done = true;
        mc.options.keyUse.setDown(false);
        mc.options.keyAttack.setDown(false);
        mc.stop();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
