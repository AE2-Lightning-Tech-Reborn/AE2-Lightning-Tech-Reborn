package com.moakiee.ae2lt.crafting.report;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.StorageHelper;
import appeng.core.definitions.AEItems;

import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopDiscoveryService;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternAuthoringService;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternRepository;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternUploadService;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuTerminalHost;

/**
 * Encodes one diagnosed loop candidate straight from the crafting report and uploads it to the
 * grid's first Tianshu, the same machine and canonical authoring path the pattern terminal uses.
 */
public final class UnencodedLoopEncoder {
    private UnencodedLoopEncoder() {
    }

    /** Returns true when the loop was stored, so the caller can replan with it. */
    public static boolean encodeAndUpload(
            ServerPlayer player,
            IGrid grid,
            AEKey what,
            int candidate,
            int executionSeedMultiplier,
            int storedTaskMultiplier) {
        var level = player.level();
        // Rediscover instead of trusting client data: the candidate order matches the report's.
        var candidates = ClosedLoopDiscoveryService.discover(grid.getCraftingService(), level, what);
        if (candidate < 0 || candidate >= candidates.size()) return fail(player, "stale");
        var authored = ClosedLoopPatternAuthoringService.createFromDraft(
                candidates.get(candidate).payload().memberPatterns(),
                what,
                Math.max(1, executionSeedMultiplier),
                Math.max(1, storedTaskMultiplier),
                level);
        if (!authored.valid()) return fail(player, "invalid");

        var available = TianshuTerminalHost.availableTianshu(grid);
        if (available.isEmpty()) return fail(player, "no_tianshu");
        // Prefer a machine that can actually hold closed loops; otherwise explain what the first one lacks.
        var target = available.get(0);
        for (var port : available) {
            if (missingPart(port) == null) {
                target = port;
                break;
            }
        }
        var missing = missingPart(target);
        if (missing != null) return fail(player, missing);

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

        var result = ClosedLoopPatternUploadService.upload(target, authored.payload());
        if (result != ClosedLoopPatternRepository.PutResult.ADDED
                && result != ClosedLoopPatternRepository.PutResult.UPDATED) {
            if (StorageHelper.poweredInsert(energy, storage, blank, 1, source) != 1) {
                player.getInventory().placeItemBackInInventory(blank.toStack());
            }
            return fail(player, switch (result) {
                case FULL -> "full";
                case UNAVAILABLE -> "unavailable";
                default -> "invalid";
            });
        }
        player.displayClientMessage(Component.translatable("ae2lt.unencoded_loop.encode.success"), false);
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
        player.displayClientMessage(Component.translatable(key), false);
        return false;
    }
}
