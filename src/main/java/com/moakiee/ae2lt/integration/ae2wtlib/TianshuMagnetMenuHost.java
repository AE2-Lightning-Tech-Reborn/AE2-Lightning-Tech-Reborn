package com.moakiee.ae2lt.integration.ae2wtlib;
import com.moakiee.ae2lt.mixin.ae2wtlib.CraftingTerminalHandlerAccessor;
import de.mari_023.ae2wtlib.wct.WCTMenuHost;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHost;
import net.minecraft.world.entity.player.Player;
/** A private native handler binds filters to the terminal being edited. */
public final class TianshuMagnetMenuHost extends WCTMenuHost {
    private final MagnetHost magnetHost;
    TianshuMagnetMenuHost(Player player, de.mari_023.ae2wtlib.terminal.WTMenuHost terminal) {
        super(player, terminal.getSlot(), terminal.getItemStack(), (p, menu) -> {});
        var handler = CraftingTerminalHandlerAccessor.ae2lt$create(player);
        var access = (CraftingTerminalHandlerAccessor) handler;
        access.ae2lt$setTerminal(terminal.getItemStack());
        access.ae2lt$setHost(terminal);
        magnetHost = new MagnetHost(handler);
    }
    public MagnetHost getBoundMagnetHost() { return magnetHost; }
}
