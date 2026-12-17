package com.moakiee.ae2lt.client.phase;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.moakiee.ae2lt.tiangong.PhasePackets.View;
import com.moakiee.ae2lt.tiangong.PhasePackets;

final class PhaseWheel extends Screen {
    private final View view;
    private int page;
    private int selected = -1;
    private boolean right;
    private boolean done;

    PhaseWheel(View view) {
        super(view.title());
        this.view = view;
    }

    private int pages() { return Math.max(1, (view.rows().size() + 7) / 8); }
    private int count() { return Math.min(8, view.rows().size() - 8 * page); }
    private int radius() { return Math.min(82, Math.min(width, height) / 3); }
    private int x(int i) { return width / 2 + (int) Math.round(radius() * Math.sin(Math.TAU * i / count())); }
    private int y(int i) { return height / 2 - (int) Math.round(radius() * Math.cos(Math.TAU * i / count())); }

    private void page(int delta) {
        page = Math.floorMod(page + delta, pages());
        selected = -1;
    }

    @Override
    public void mouseMoved(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0;
        if (Math.hypot(dx, dy) < 31 || count() == 0) selected = -1;
        else selected = Math.floorMod((int) Math.round(Math.atan2(dx, -dy) * count() / Math.TAU), count());
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        int delta = vertical > 0 ? -1 : 1;
        if (right && count() > 0) selected = Math.floorMod(selected < 0 ? (delta > 0 ? 0 : -1) : selected + delta, count());
        else page(delta);
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 1) right = true;
        if (button != 0) return true;
        double dx = x - width / 2.0, dy = y - height / 2.0;
        if (Math.abs(dx) < 27 && Math.abs(dy) < 10) finish(view.custom());
        else if (pages() > 1 && Math.abs(dx) < 38 && dy >= 11 && dy < 28) page(dx < 0 ? -1 : 1);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 1) right = false;
        if (PhaseKeys.WHEEL.matchesMouse(button)) release();
        return true;
    }

    private void release() {
        finish(selected < 0 ? PhasePackets.CLOSE : view.rows().get(8 * page + selected).click());
    }

    private void finish(int action) {
        if (done) return;
        done = true;
        PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), action < 0 ? PhasePackets.CLOSE : action,
                hasShiftDown(), "", 0));
        super.onClose();
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (PhaseKeys.WHEEL.matches(key, scan)) release();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) onClose();
        return true;
    }

    @Override public void onClose() { finish(PhasePackets.CLOSE); }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0x7705101b);
        int cx = width / 2, cy = height / 2;
        for (int i = 0; i < count(); i++) {
            var row = view.rows().get(8 * page + i);
            int x = x(i), y = y(i);
            int color = row.state() < 0 ? hasShiftDown() && i == selected ? 0xffffaa50 : 0xfff86f76
                    : i == selected ? 0xff7deaff : row.state() > 0 ? 0xff89ebb2 : 0xff577089;
            g.fill(x - 17, y - 17, x + 17, y + 17, color);
            g.fill(x - 16, y - 16, x + 16, y + 16, i == selected ? 0xff24546b : 0xff101d30);
            g.renderItem(row.icon().getDefaultInstance(), x - 8, y - 8);
            if (row.state() != 0) g.drawString(font, row.state() > 0 ? "✓" : "!", x + 8, y - 14, color);
        }
        g.fill(cx - 27, cy - 10, cx + 27, cy + 10, 0xff162b42);
        g.drawCenteredString(font, PhaseScreen.tr("custom"), cx, cy - 4, 0xffe7fbff);
        if (pages() > 1) g.drawCenteredString(font, "‹   " + (page + 1) + " / " + pages() + "   ›", cx, cy + 14, 0xff83cbee);
        if (selected >= 0) {
            var row = view.rows().get(8 * page + selected);
            var text = row.title().copy();
            if (!row.hint().getString().isBlank()) text.append("\n").append(row.hint());
            g.renderTooltip(font, font.split(text, Math.min(210, width - 34)), mx, my);
        } else g.drawCenteredString(font, view.title(), cx, 9, 0xffd6edfc);
    }
}
