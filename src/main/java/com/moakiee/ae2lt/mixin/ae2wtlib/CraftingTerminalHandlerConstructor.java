package com.moakiee.ae2lt.mixin.ae2wtlib;

import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Creates a menu-owned native handler without touching WTLib's per-player handler map. */
@Mixin(value = CraftingTerminalHandler.class, remap = false)
public interface CraftingTerminalHandlerConstructor {
    @Invoker("<init>")
    static CraftingTerminalHandler ae2lt$create(Player player) {
        throw new AssertionError("Constructor invoker was not applied");
    }

    /** Only called on the private menu-owned instance, never on the native player handler. */
    @Mutable
    @Accessor("player")
    void ae2lt$releasePlayer(Player player);
}
