package com.moakiee.ae2lt.command;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class FrequencySuperadminCommands {

    private FrequencySuperadminCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ae2lt")
                .then(Commands.literal("frequency")
                        .then(Commands.literal("superadmin")
                                .requires(source -> Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(source)
                                        && source.getEntity() instanceof ServerPlayer)
                                .then(Commands.literal("on")
                                        .executes(context -> setMode(context.getSource(), true)))
                                .then(Commands.literal("off")
                                        .executes(context -> setMode(context.getSource(), false)))
                                .then(Commands.literal("status")
                                        .executes(context -> showStatus(context.getSource()))))));
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var manager = WirelessFrequencyManager.get(player.level().getServer());
            if (manager != null) {
                manager.setFrequencySuperadminMode(player.getUUID(), false);
            }
        }
    }

    private static int setMode(CommandSourceStack source, boolean enabled) {
        ServerPlayer player = (ServerPlayer) source.getEntity();
        var manager = WirelessFrequencyManager.get(player.level().getServer());
        if (manager == null) {
            source.sendFailure(Component.translatable("commands.ae2lt.frequency_superadmin.unavailable"));
            return 0;
        }

        manager.setFrequencySuperadminMode(player.getUUID(), enabled);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "commands.ae2lt.frequency_superadmin.enabled"
                : "commands.ae2lt.frequency_superadmin.disabled"), false);
        return 1;
    }

    private static int showStatus(CommandSourceStack source) {
        ServerPlayer player = (ServerPlayer) source.getEntity();
        boolean enabled = WirelessFrequencyManager.isSuperadminModeEnabled(player.getUUID());
        source.sendSuccess(() -> Component.translatable(enabled
                ? "commands.ae2lt.frequency_superadmin.status_enabled"
                : "commands.ae2lt.frequency_superadmin.status_disabled"), false);
        return 1;
    }
}
