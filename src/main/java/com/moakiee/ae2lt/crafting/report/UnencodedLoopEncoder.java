package com.moakiee.ae2lt.crafting.report;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import net.minecraft.world.item.ItemStack;
import appeng.api.storage.StorageHelper;
import appeng.core.definitions.AEItems;

import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.ae2lt.logic.tianshu.loop.TianshuSeedRefillService;
import com.moakiee.ae2lt.logic.tianshu.terminal.SeedRefillSync;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket.Action;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternAuthoringService;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternRepository;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternUploadService;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuTerminalHost;

public final class UnencodedLoopEncoder {
    private UnencodedLoopEncoder() {
    }

    public static boolean encode(ServerPlayer player, IGrid grid, @Nullable ClosedLoopPatternPayload candidate,
            EncodeUnencodedLoopPacket request) {
        if (candidate == null) return fail(player, "stale");
        var authored = ClosedLoopPatternAuthoringService.createFromDraft(
                candidate.memberPatterns(), request.what(), request.executionSeedMultiplier(),
                request.storedTaskMultiplier(), player.level());
        if (!authored.valid()) return fail(player, "invalid");

        TianshuSupercomputerPortBlockEntity target = null;
        ItemStack encoded = ItemStack.EMPTY;
        if (request.action() == Action.GIVE) {
            encoded = ((ClosedLoopPatternItem) ModItems.CLOSED_LOOP_PATTERN.get())
                    .createStack(authored.payload(), player.registryAccess());
        } else {
            var available = TianshuTerminalHost.availableTianshu(grid);
            if (available.isEmpty()) return fail(player, "no_tianshu");
            target = available.stream().filter(port -> missingPart(port) == null).findFirst().orElse(available.getFirst());
            var missing = missingPart(target);
            if (missing != null) return fail(player, missing);
        }

        // The terminal charges one blank pattern per encoded closed loop; so does this shortcut.
        var storage = grid.getStorageService().getInventory();
        var energy = grid.getEnergyService();
        var source = IActionSource.ofPlayer(player);
        var blank = AEItemKey.of(AEItems.BLANK_PATTERN.asItem());
        if (storage.extract(blank, 1, Actionable.SIMULATE, source) <= 0) {
            return failWith(player, "ae2lt.tianshu.encode.missing_blank");
        }
        if (StorageHelper.poweredExtraction(energy, storage, blank, 1, source) <= 0) {
            return failWith(player, "ae2lt.tianshu.encode.insufficient_power");
        }

        if (request.action() == Action.GIVE) {
        if (!player.getInventory().add(encoded)) player.drop(encoded, false, net.minecraft.util.Prediction.SERVER_ONLY);
            com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable("ae2lt.unencoded_loop.encode.delivered"), false);
            return false;
        }
        var result = ClosedLoopPatternUploadService.upload(target, authored.payload());
        if (result != ClosedLoopPatternRepository.PutResult.ADDED
                && result != ClosedLoopPatternRepository.PutResult.UPDATED) {
            if (storage.insert(blank, 1, Actionable.MODULATE, source) == 0) {
                var refund = blank.toStack();
        if (!player.getInventory().add(refund)) player.drop(refund, false, net.minecraft.util.Prediction.SERVER_ONLY);
            }
            return fail(player, switch (result) {
                case FULL -> "full";
                case UNAVAILABLE -> "unavailable";
                default -> "invalid";
            });
        }
        var message = Component.translatable("ae2lt.unencoded_loop.encode.success");
        if (request.action() == Action.UPLOAD_AND_REFILL) {
            var refill = TianshuSeedRefillService.refillPattern(target, authored.payload());
            message.append(" · ").append(SeedRefillSync.of(refill).statusText());
        }
        player.sendSystemMessage(message);
        return true;
    }

    private static @Nullable String missingPart(TianshuSupercomputerPortBlockEntity port) {
        if (!port.isFormed()) return "not_formed";
        var profile = port.getFunctionProfile();
        if (profile.closedLoopPatternCapacity() <= 0) return "no_pattern_storage";
        if (!profile.supportsClosedLoopSeeds()) return "no_seed_storage";
        return null;
    }

    private static boolean fail(ServerPlayer player, String reason) {
        return failWith(player, "ae2lt.unencoded_loop.encode." + reason);
    }

    private static boolean failWith(ServerPlayer player, String key) {
        player.sendSystemMessage(Component.translatable(key));
        return false;
    }
}
