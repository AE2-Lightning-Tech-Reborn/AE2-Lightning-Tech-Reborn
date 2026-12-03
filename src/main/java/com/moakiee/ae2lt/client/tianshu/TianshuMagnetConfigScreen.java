package com.moakiee.ae2lt.client.tianshu;

import java.util.function.Supplier;

import appeng.api.config.IncludeExclude;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.Icon;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.IconButton;
import com.moakiee.ae2lt.menu.TianshuMagnetConfigMenu;
import de.mari_023.ae2wtlib.TextConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Reuses the native filter layout, slot semantics, labels and MagnetHost operations. */
public final class TianshuMagnetConfigScreen extends AEBaseScreen<TianshuMagnetConfigMenu> {
    public TianshuMagnetConfigScreen(TianshuMagnetConfigMenu menu, Inventory inventory,
            Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
        appeng.client.gui.implementations.AESubScreen.addBackButton(menu, "back", widgets);
        button("pickup_mode", () -> modeIcon(true), () -> TextConstants.getPickupMode(
                menu.getMagnetHost().getPickupMode()), menu::togglePickupMode);
        button("insert_mode", () -> modeIcon(false), () -> TextConstants.getInsertMode(
                menu.getMagnetHost().getInsertMode()), menu::toggleInsertMode);
        button("copy_up", () -> Icon.ARROW_UP, () -> TextConstants.COPY_PICKUP, menu::copyUp);
        button("copy_down", () -> Icon.ARROW_DOWN, () -> TextConstants.COPY_INSERT, menu::copyDown);
        button("switch", () -> Icon.SCHEDULING_ROUND_ROBIN, () -> TextConstants.SWITCH, menu::switchInsertPickup);
    }

    private Icon modeIcon(boolean pickup) {
        var host = menu.getMagnetHost();
        var mode = host == null ? IncludeExclude.WHITELIST
                : pickup ? host.getPickupMode() : host.getInsertMode();
        return mode == IncludeExclude.WHITELIST ? Icon.WHITELIST : Icon.BLACKLIST;
    }

    private void button(String name, Supplier<Icon> icon, Supplier<Component> text, Runnable action) {
        widgets.add(name, new IconButton(ignored -> action.run()) {
            @Override protected Icon getIcon() { return icon.get(); }
            @Override public Component getMessage() {
                return menu.getMagnetHost() == null ? Component.empty() : text.get();
            }
        });
    }
}
