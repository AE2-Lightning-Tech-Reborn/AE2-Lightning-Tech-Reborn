package com.moakiee.ae2lt.client.phase;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.network.NetworkInit;
import com.moakiee.ae2lt.tiangong.PhasePackets;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;

final class PhaseWheel extends Screen {
    private static final int PAGE_SIZE = 8;
    private static final int DEAD_ZONE = 7;
    private static final double HALF_GAP = 1.25;
    private static final int CURRENT = 0xff87f4bc;
    private static final int FOCUS = 0xff9ff5ff;
    private static final int BLOCKED = 0xffff8e89;
    private static final int PARTIAL = 0xffffc372;
    private static final int TEXT = 0xfff0f0f0;

    private record Sector(double start, double end, int inner, int outer, Component title, ItemStack icon,
                          int state, int action, String missing) {
        Sector(double start, double end, int inner, int outer, Row row) {
            this(start, end, inner, outer, row.title(), row.icon().getDefaultInstance(), row.state(), row.action(),
                    row.state() < 0 ? row.hint().getString().lines().findFirst().orElse("") : "");
        }

        boolean hub() { return inner == DEAD_ZONE; }
        boolean form() { return start < 0; }
        boolean preset() { return !form() && action >= 0; }
        boolean blocked() { return state < 0 || action < 0; }

        double trim(double distance) { return Math.asin(HALF_GAP / distance); }

        boolean contains(double distance, double angle) {
            if (distance < inner || distance > outer) return false;
            double trim = trim(distance);
            return angle >= start + trim && angle <= end - trim;
        }
    }

    private final View view;
    private final List<Sector> sectors = new ArrayList<>();
    private final int pages;
    private final Component current;
    private int radius;
    private int ringInner;
    private int page;
    private int visiblePhases;
    private Sector pointed;
    private boolean done;

    PhaseWheel(View view) {
        super(view.phase());
        this.view = view;
        pages = Math.max(1, (view.rows().size() + PAGE_SIZE - 1) / PAGE_SIZE);
        var form = view.forms().stream().filter(row -> row.state() > 0).findFirst();
        var label = PhaseScreen.tr("section.current").copy().append("  ·  ");
        form.ifPresent(row -> label.append(row.title()).append("  /  "));
        current = label.append(view.phase());
    }

    @Override
    protected void init() {
        radius = Mth.clamp(Math.min(width, height) / 2 - 30, 80, 144);
        ringInner = Math.max(40, radius * 43 / 100) + 4;
        layout();
    }

    int ringMiddle() {
        return (ringInner + radius) / 2;
    }

    private void layout() {
        pointed = null;
        sectors.clear();
        int hub = ringInner - 4;
        if (!view.forms().isEmpty()) {
            sectors.add(new Sector(-Math.PI, 0, DEAD_ZONE, hub, view.forms().get(0)));
        }
        var custom = PhaseScreen.tr("custom");
        sectors.add(new Sector(0, Math.PI, DEAD_ZONE, hub, custom, Items.BOOK.getDefaultInstance(),
                view.phase().equals(custom) ? 1 : 0, view.custom(), ""));

        int forms = view.forms().size() - 1;
        for (int index = 0; index < forms; index++) {
            double step = Math.PI / forms;
            sectors.add(new Sector(-(index + 1) * step, -index * step, ringInner, radius, view.forms().get(index + 1)));
        }
        int first = page * PAGE_SIZE;
        visiblePhases = Math.min(PAGE_SIZE, view.rows().size() - first);
        for (int index = 0; index < visiblePhases; index++) {
            double step = Math.PI / visiblePhases;
            sectors.add(new Sector(index * step, (index + 1) * step, ringInner, radius, view.rows().get(first + index)));
        }
        if (visiblePhases == 0) {
            sectors.add(new Sector(0, Math.PI, ringInner, radius, PhaseScreen.tr("no_presets"),
                    ItemStack.EMPTY, 0, -1, ""));
        }
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        double offsetX = mouseX - width / 2.0;
        double offsetY = mouseY - height / 2.0;
        double distance = Math.min(radius, Math.hypot(offsetX, offsetY));
        double angle = Math.atan2(offsetY, offsetX);
        pointed = null;
        for (var sector : sectors) {
            if (!sector.icon().isEmpty() && sector.contains(distance, angle)) {
                pointed = sector;
                break;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double vertical) {
        if (pages > 1 && mouseY > height / 2.0 && vertical != 0) {
            page = Math.floorMod(page + (vertical > 0 ? -1 : 1), pages);
            layout();
            mouseMoved(mouseX, mouseY);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (PhaseKeys.WHEEL.matchesMouse(button)) {
            mouseMoved(mouseX, mouseY);
            finish(pointed);
        }
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (PhaseKeys.WHEEL.matches(key, scan)) finish(pointed);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) onClose();
        return true;
    }

    private void finish(Sector target) {
        if (done) return;
        done = true;
        boolean force = target != null && target.preset() && hasShiftDown();
        boolean blocked = target != null && target.blocked() && !force;
        int action = target != null && !blocked ? target.action() : PhasePackets.CLOSE;
        if (blocked && minecraft != null && minecraft.player != null) {
            Component hint = target.preset() ? PhaseScreen.tr("radial.shift")
                    : target.missing().isBlank() ? PhaseScreen.tr("missing") : Component.literal(target.missing());
            minecraft.player.displayClientMessage(hint, true);
        }
        NetworkInit.sendToServer(new PhasePackets.Request(view.session(), action, force, "", 0));
        super.onClose();
    }

    @Override public void onClose() { finish(null); }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        GuiSprite.COMMON_DIMMER.overlay(graphics, 0, 0, width, height);
        graphics.pose().pushPose();
        graphics.pose().translate(width / 2f, height / 2f, 0);
        boolean shift = pointed != null && pointed.preset() && hasShiftDown();
        var buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        var matrix = graphics.pose().last().pose();
        for (var sector : sectors) drawSector(buffer, matrix, sector, shift);
        graphics.flush();
        for (var sector : sectors) drawContent(graphics, sector);
        drawLabels(graphics, shift);
        graphics.pose().popPose();
    }

    private int accent(Sector sector, boolean shift) {
        if (sector.icon().isEmpty()) return 0xff7a7a7a;
        if (sector.blocked()) return sector == pointed && shift ? PARTIAL : BLOCKED;
        if (sector == pointed) return FOCUS;
        if (sector.state() > 0) return CURRENT;
        return sector.form() ? 0xff77bada : 0xffb8b8c8;
    }

    private void drawSector(VertexConsumer buffer, Matrix4f matrix, Sector sector, boolean shift) {
        boolean focused = sector == pointed;
        boolean marked = sector.state() != 0;
        int edge = accent(sector, shift) & 0xffffff;
        // 1.20.1 neutral charcoal base for form / preset halves.
        int base = sector.form() ? 0xc0242424 : 0xc02c2c2c;
        int glow = focused ? 0x99000000 | edge : marked ? 0x65000000 | edge : 0x24000000 | edge;
        double rim = focused ? 3 : marked ? 2 : 1;
        band(buffer, matrix, sector, sector.inner(), sector.outer(), base, base);
        band(buffer, matrix, sector, sector.inner(), sector.outer() - rim, 0x06000000 | edge, glow);
        band(buffer, matrix, sector, sector.outer() - rim, sector.outer(),
                (focused || marked ? 0xff000000 : 0x9a000000) | edge, 0xe0000000 | edge);
        if (focused) band(buffer, matrix, sector, sector.inner(), sector.inner() + 1.5,
                0xff000000 | edge, 0x33000000 | edge);
    }

    private static void band(VertexConsumer buffer, Matrix4f matrix, Sector sector, double inner, double outer,
                             int inside, int outside) {
        double span = sector.end() - sector.start();
        int steps = (int) Math.ceil(sector.outer() * span / 4);
        double innerTrim = sector.trim(inner);
        double outerTrim = sector.trim(outer);
        double innerStep = (span - 2 * innerTrim) / steps;
        double outerStep = (span - 2 * outerTrim) / steps;
        double innerAngle = sector.start() + innerTrim;
        double outerAngle = sector.start() + outerTrim;
        for (int step = 0; step < steps; step++) {
            vertex(buffer, matrix, inner, innerAngle, inside);
            vertex(buffer, matrix, inner, innerAngle + innerStep, inside);
            vertex(buffer, matrix, outer, outerAngle + outerStep, outside);
            vertex(buffer, matrix, outer, outerAngle, outside);
            innerAngle += innerStep;
            outerAngle += outerStep;
        }
    }

    private static void vertex(VertexConsumer buffer, Matrix4f matrix, double radius, double angle, int color) {
        int a = (color >>> 24) & 0xff;
        int r = (color >>> 16) & 0xff;
        int g = (color >>> 8) & 0xff;
        int b = color & 0xff;
        buffer.vertex(matrix, (float) (radius * Math.cos(angle)), (float) (radius * Math.sin(angle)), 0)
                .color(r, g, b, a)
                .endVertex();
    }

    private void drawContent(GuiGraphics graphics, Sector sector) {
        int color = sector.state() > 0 ? CURRENT : sector.blocked() ? BLOCKED : TEXT;
        if (sector.hub()) {
            int direction = sector.form() ? -1 : 1;
            graphics.renderItem(sector.icon(), -8, direction * (sector.outer() - 11) - 8);
            graphics.drawCenteredString(font, sector.title().getString(),
                    0, direction * (DEAD_ZONE + 8) - 4, color);
            return;
        }
        int middle = ringMiddle();
        if (sector.icon().isEmpty()) {
            caption(graphics, sector.title().getString(), 0, middle - 4, radius * 4 / 3, 0xffbdbdbd);
            return;
        }
        double angle = (sector.start() + sector.end()) / 2;
        double horizontal = Math.cos(angle);
        double vertical = Math.sin(angle);
        boolean dense = !sector.form() && visiblePhases > 6;
        boolean compact = radius < 90 || dense && radius < 126;
        int size = compact ? 6 : sector.form() && radius < 96 ? 7 : 8;
        int reach = middle + 2;
        if (sector.form()) reach = Math.max(reach, Math.min(83, radius - 14));
        boolean label = !sector.form() && radius >= 80;
        int iconX = (int) Math.round(horizontal * reach);
        int iconY = (int) Math.round(vertical * reach) - (label ? size - 2 : 0);
        graphics.pose().pushPose();
        graphics.pose().translate(iconX, iconY, 0);
        graphics.pose().scale(size / 8f, size / 8f, 1);
        graphics.renderItem(sector.icon(), -8, -8);
        graphics.pose().popPose();
        if (label) {
            int limit = visiblePhases == 1 ? radius - 30 : (radius - ringInner) * 2 / (dense ? 5 : 4);
            int labelX = iconX + (dense ? (int) Math.round(6 * horizontal) : 0);
            caption(graphics, sector.title().getString(), labelX, iconY + size + 1, limit, color);
        }
        if (sector.state() != 0) {
            int marker = sector.inner() + 6;
            graphics.drawCenteredString(font, sector.state() > 0 ? "✓" : "!",
                    (int) Math.round(horizontal * marker), (int) Math.round(vertical * marker) - 4, color);
        }
    }

    private void drawLabels(GuiGraphics graphics, boolean shift) {
        caption(graphics, current.getString(), 0, -radius - 19, width - 24, CURRENT);
        String selection = pointed == null
                ? PhaseScreen.tr("radial.release", PhaseKeys.WHEEL.getTranslatedKeyMessage()).getString()
                : PhaseScreen.tr(pointed.form() ? "section.form" : "phase_label").getString() + "  ·  "
                        + pointed.title().getString();
        if (pointed != null && pointed.blocked()) {
            String detail = pointed.missing().isBlank() ? PhaseScreen.tr("missing").getString() : pointed.missing();
            selection += "   !  " + detail;
        }
        String counter = pages > 1 ? PhaseScreen.tr("radial.page", (page + 1) + " / " + pages).getString() : "";
        if (pointed != null && pointed.preset() && (pointed.blocked() || shift)) {
            if (!counter.isEmpty()) counter += "    ·    ";
            counter += PhaseScreen.tr(shift ? "radial.partial" : "radial.shift").getString();
        }
        boolean tightBottom = height / 2 + radius + 27 > height - 22;
        if (tightBottom && !counter.isEmpty()) {
            caption(graphics, selection + "   ·   " + counter, 0, radius + 4, width - 24,
                    shift ? PARTIAL : pointed == null ? TEXT : accent(pointed, shift));
        } else {
            caption(graphics, selection, 0, radius + 5, width - 24, pointed == null ? TEXT : accent(pointed, shift));
            if (!counter.isEmpty()) caption(graphics, counter, 0, radius + 17, width - 24, shift ? PARTIAL : TEXT);
        }
    }

    private void caption(GuiGraphics graphics, String text, int center, int top, int limit, int color) {
        if (font.width(text) > limit) text = font.plainSubstrByWidth(text, limit - font.width("…")) + "…";
        int half = (font.width(text) + 1) / 2;
        GuiSprite.COMMON_PILL_DARK.draw(graphics, center - half - 4, top - 2, half * 2 + 8, 12);
        graphics.drawCenteredString(font, text, center, top, color);
    }
}
