package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.AEBaseScreen;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import java.util.List;
import appeng.menu.me.common.MEStorageMenu;
import appeng.client.gui.style.PaletteColor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

final class TianshuUploadAliasConfirmScreen<M extends MEStorageMenu> extends TianshuUploadAliasScreen<M> {
    private final Component message;
    private int scroll;
    private final Button cancel;
    private final Button confirm;

    TianshuUploadAliasConfirmScreen(AEBaseScreen<M> parent, Component message, String action, Runnable accepted) {
        super(parent, "/screens/tianshu_upload_alias_confirm.json", "confirm");
        this.message = message;
        cancel = button("cancel", text("cancel"), this::onClose);
        confirm = button("confirm", text(action), () -> { returnToParent(); accepted.run(); });
    }

    @Override
    protected void buildPage(UIElement root) {
        super.buildPage(root);
        place(root, cancel, 8, imageHeight - 26, (imageWidth - 24) / 2);
        place(root, confirm, imageWidth / 2 + 4, imageHeight - 26, (imageWidth - 24) / 2);
        root.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            int count = Math.max(1, (imageHeight - 64) / font.lineHeight);
            scroll = Math.max(0, Math.min(font.split(message, imageWidth - 16).size() - count,
                    scroll - (int) event.deltaY * 3));
        });
    }

    @Override
    protected void focusPage() {
        cancel.focus();
    }

    @Override
    protected List<Button> focusOrder() {
        return List.of(cancel, confirm);
    }

    @Override
    protected void drawPage(GuiGraphics g, int mx, int my) {
        super.drawPage(g, mx, my);
        var lines = font.split(message, imageWidth - 16);
        int count = Math.max(1, (imageHeight - 64) / font.lineHeight);
        scroll = Math.min(scroll, Math.max(0, lines.size() - count));
        for (int row = 0; row < count && row + scroll < lines.size(); row++)
            com.lowdragmc.lowdraglib2.gui.LDLibFonts.drawText(g, font, lines.get(row + scroll),
                    8, 30 + row * font.lineHeight, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
    }
}
