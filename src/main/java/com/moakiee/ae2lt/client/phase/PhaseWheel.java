package com.moakiee.ae2lt.client.phase;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages;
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
    private static final int TEXT = 0xffedf7ff;
    private static final float OPEN_DURATION_MS = 195.0F;
    private static final float PAGE_DURATION_MS = 125.0F;
    private static final double HUB_HOVER_EXPAND = 1.2;
    private static final double RING_HOVER_EXPAND = 3.5;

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

        double trim(double distance) { return Math.asin(Math.clamp(HALF_GAP / Math.max(distance, 0.1), -0.99, 0.99)); }

        boolean contains(double distance, double angle) {
            if (distance < inner || distance > outer) return false;
            double trim = trim(distance);
            return angle >= start + trim && angle <= end - trim;
        }
    }

    private final View view;
    private final List<Sector> sectors = new ArrayList<>();
    private final Map<Sector, Float> hoverProgress = new IdentityHashMap<>();
    private final int pages;
    private final Component current;
    private final long openedAtMs = Util.getMillis();
    private long pageChangedAtMs = -1L;
    private long lastRenderMs = -1L;
    private int radius;
    private int ringInner;
    private int page;
    private int visiblePhases;
    private Sector pointed;
    private boolean done;

    PhaseWheel(View view) {
        super(view.phase());
        this.view = view;
        pages = Math.max(1, Math.ceilDiv(view.rows().size(), PAGE_SIZE));
        var form = view.forms().stream().filter(row -> row.state() > 0).findFirst();
        var label = PhaseScreen.tr("section.current").copy().append("  ·  ");
        form.ifPresent(row -> label.append(row.title()).append("  /  "));
        current = label.append(view.phase());
    }

    @Override
    protected void init() {
        radius = Math.clamp(Math.min(width, height) / 2 - 30, 80, 144);
        ringInner = Math.max(40, radius * 43 / 100) + 4;
        layout();
    }

    int ringMiddle() {
        return (ringInner + radius) / 2;
    }

    private void layout() {
        pointed = null;
        sectors.clear();
        hoverProgress.clear();
        int hub = ringInner - 4;
        if (!view.forms().isEmpty()) {
            sectors.add(new Sector(-Math.PI, 0, DEAD_ZONE, hub, view.forms().getFirst()));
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
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (pages > 1 && mouseY > height / 2.0 && vertical != 0) {
            page = Math.floorMod(page + (vertical > 0 ? -1 : 1), pages);
            pageChangedAtMs = Util.getMillis();
            layout();
            mouseMoved(mouseX, mouseY);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (PhaseKeys.WHEEL.matchesMouse(event)) {
            mouseMoved(event.x(), event.y());
            finish(pointed);
        }
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (PhaseKeys.WHEEL.matches(event)) finish(pointed);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) onClose();
        return true;
    }

    private void finish(Sector target) {
        if (done) return;
        done = true;
        boolean force = target != null && target.preset() && minecraft.hasShiftDown();
        boolean blocked = target != null && target.blocked() && !force;
        int action = target != null && !blocked ? target.action() : PhasePackets.CLOSE;
        if (blocked && minecraft != null && minecraft.player != null) {
            Component hint = target.preset() ? PhaseScreen.tr("radial.shift")
                    : target.missing().isBlank() ? PhaseScreen.tr("missing") : Component.literal(target.missing());
            LegacyPlayerMessages.display(minecraft.player, hint, true);
        }
        ClientPacketDistributor.sendToServer(new PhasePackets.Request(view.session(), action, force, "", 0));
        super.onClose();
    }

    @Override public void onClose() { finish(null); }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        float dt = lastRenderMs < 0L ? 0.0F : Math.min(0.05F, Math.max(0.0F, (now - lastRenderMs) / 1000.0F));
        lastRenderMs = now;
        float openRaw = Mth.clamp((now - openedAtMs) / OPEN_DURATION_MS, 0.0F, 1.0F);
        float dimmerAlpha = easeOutCubic(Mth.clamp(openRaw / 0.72F, 0.0F, 1.0F));
        float pageRaw = pageChangedAtMs < 0L ? 1.0F : Mth.clamp((now - pageChangedAtMs) / PAGE_DURATION_MS, 0.0F, 1.0F);
        if (pageRaw >= 1.0F) pageChangedAtMs = -1L;

        updateHoverProgress(dt);

        GuiSprite.COMMON_DIMMER.overlayTintedArgb(graphics, 0, 0, width, height, scaleAlpha(0xFFFFFFFF, dimmerAlpha));
        graphics.pose().pushMatrix();
        graphics.pose().translate(width / 2.0F, height / 2.0F);
        boolean shift = pointed != null && pointed.preset() && minecraft.hasShiftDown();
        var anims = new ArrayList<SectorAnim>(sectors.size());
        for (var sector : sectors) anims.add(sectorAnim(sector, openRaw, pageRaw));
        var matrix = new Matrix3x2f(graphics.pose());
        var bounds = new ScreenRectangle(0, 0, width, height);
        var snapshotSectors = List.copyOf(sectors);
        var snapshotAnims = List.copyOf(anims);
        var pointedRef = pointed;
        graphics.submitGuiElementRenderState(new GuiElementRenderState() {
            @Override
            public void buildVertices(VertexConsumer buffer) {
                if (openRaw < 1.0F) {
                    drawOpenPulse(buffer, matrix, openRaw);
                }
                for (int i = 0; i < snapshotSectors.size(); i++) {
                    drawSector(buffer, matrix, snapshotSectors.get(i), pointedRef, shift, snapshotAnims.get(i));
                }
            }

            @Override public RenderPipeline pipeline() { return RenderPipelines.GUI; }
            @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
            @Override public ScreenRectangle scissorArea() { return null; }
            @Override public ScreenRectangle bounds() { return bounds; }
        });
        for (int i = 0; i < sectors.size(); i++) {
            drawContent(graphics, sectors.get(i), anims.get(i));
        }
        drawLabels(graphics, shift, openRaw);
        graphics.pose().popMatrix();
    }

    private record SectorAnim(float scale, float iconScale, float alpha, double expand) {}

    private void updateHoverProgress(float dt) {
        float blend = dt <= 0.0F ? 1.0F : 1.0F - (float) Math.exp(-dt * 22.0);
        for (var sector : sectors) {
            float target = sector == pointed ? 1.0F : 0.0F;
            float current = hoverProgress.getOrDefault(sector, 0.0F);
            float next = current + (target - current) * blend;
            if (Math.abs(next - target) < 0.005F) next = target;
            hoverProgress.put(sector, next);
        }
    }

    private SectorAnim sectorAnim(Sector sector, float openRaw, float pageRaw) {
        float t;
        if (sector.hub()) {
            t = Mth.clamp(openRaw / 0.70F, 0.0F, 1.0F);
        } else {
            double mid = (sector.start() + sector.end()) * 0.5;
            double axis = sector.form() ? -Math.PI * 0.5 : Math.PI * 0.5;
            float angular = (float) Math.min(1.0, Math.abs(mid - axis) / (Math.PI * 0.5));
            float delay = 0.04F + angular * 0.12F;
            t = Mth.clamp((openRaw - delay) / (1.0F - delay), 0.0F, 1.0F);
        }
        float scale = t >= 1.0F ? 1.0F : Mth.lerp(easeOutBack(t, 1.15F), 0.72F, 1.0F);
        float iconScale = t >= 1.0F ? 1.0F : Mth.lerp(easeOutBack(t, 0.85F), 0.58F, 1.0F);
        float alpha = easeOutCubic(Mth.clamp(t * 1.4F, 0.0F, 1.0F));
        if (!sector.hub() && !sector.form() && pageRaw < 1.0F) {
            float pageScale = Mth.lerp(easeOutBack(pageRaw, 0.8F), 0.86F, 1.0F);
            scale *= pageScale;
            iconScale *= pageScale;
            alpha *= easeOutCubic(Mth.clamp(pageRaw * 1.35F, 0.0F, 1.0F));
        }
        float hover = hoverProgress.getOrDefault(sector, 0.0F);
        double expand = (sector.hub() ? HUB_HOVER_EXPAND : RING_HOVER_EXPAND) * hover * easeOutCubic(t);
        return new SectorAnim(scale, iconScale, alpha, expand);
    }

    private void drawOpenPulse(VertexConsumer buffer, Matrix3x2f matrix, float openRaw) {
        float progress = easeOutCubic(openRaw);
        float fade = openRaw < 0.25F ? openRaw / 0.25F : 1.0F - (openRaw - 0.25F) / 0.75F;
        float alpha = Mth.clamp(fade * 0.58F, 0.0F, 1.0F);
        if (alpha <= 0.01F) return;
        double outer = Mth.lerp(progress, DEAD_ZONE + 4.0, radius + 10.0);
        double thickness = Mth.lerp(progress, 4.0, 1.2);
        double inner = Math.max(DEAD_ZONE, outer - thickness);
        int inside = scaleAlpha(0x289FF5FF, alpha);
        int outside = scaleAlpha(0xD087F4BC, alpha);
        int steps = 48;
        double stepAngle = (Math.PI * 2.0) / steps;
        for (int i = 0; i < steps; i++) {
            double a0 = i * stepAngle;
            double a1 = (i + 1) * stepAngle;
            vertex(buffer, matrix, inner, a0, inside);
            vertex(buffer, matrix, inner, a1, inside);
            vertex(buffer, matrix, outer, a1, outside);
            vertex(buffer, matrix, outer, a0, outside);
        }
    }

    private static int accentFor(Sector sector, Sector focusedSector, boolean shift) {
        if (sector.icon().isEmpty()) return 0xff607588;
        if (sector.blocked()) return sector == focusedSector && shift ? PARTIAL : BLOCKED;
        if (sector == focusedSector) return FOCUS;
        if (sector.state() > 0) return CURRENT;
        return sector.form() ? 0xff77bada : 0xffb4a7ed;
    }

    private int accent(Sector sector, boolean shift) {
        return accentFor(sector, pointed, shift);
    }

    private static void drawSector(VertexConsumer buffer, Matrix3x2f matrix, Sector sector,
                                   Sector focusedSector, boolean shift, SectorAnim anim) {
        if (anim.alpha() <= 0.01F) return;
        boolean focused = sector == focusedSector;
        boolean marked = sector.state() != 0;
        int edge = accentFor(sector, focusedSector, shift) & 0xffffff;
        int base = scaleAlpha(sector.form() ? 0xc0091b2c : 0xc015152b, anim.alpha());
        int glow = scaleAlpha(focused ? 0x99000000 | edge : marked ? 0x65000000 | edge : 0x24000000 | edge, anim.alpha());
        double inner = sector.inner() * anim.scale();
        double outer = sector.outer() * anim.scale() + anim.expand();
        double rim = focused ? 3 : marked ? 2 : 1;
        if (outer <= inner + rim) return;
        band(buffer, matrix, sector, inner, outer, base, base);
        band(buffer, matrix, sector, inner, outer - rim, scaleAlpha(0x06000000 | edge, anim.alpha()), glow);
        band(buffer, matrix, sector, outer - rim, outer,
                scaleAlpha((focused || marked ? 0xff000000 : 0x9a000000) | edge, anim.alpha()),
                scaleAlpha(0xe0000000 | edge, anim.alpha()));
        if (focused) band(buffer, matrix, sector, inner, inner + 1.5,
                scaleAlpha(0xff000000 | edge, anim.alpha()), scaleAlpha(0x33000000 | edge, anim.alpha()));
    }

    private static void band(VertexConsumer buffer, Matrix3x2f matrix, Sector sector, double inner, double outer,
                             int inside, int outside) {
        double span = sector.end() - sector.start();
        int steps = Math.max(1, (int) Math.ceil(outer * span / 4));
        double innerTrim = sector.trim(inner);
        double outerTrim = sector.trim(outer);
        if (2 * innerTrim >= span || 2 * outerTrim >= span) return;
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

    private static void vertex(VertexConsumer buffer, Matrix3x2f matrix, double radius, double angle, int color) {
        Vector2f pos = matrix.transformPosition((float) (radius * Math.cos(angle)), (float) (radius * Math.sin(angle)), new Vector2f());
        buffer.addVertex(pos.x, pos.y, 0.0F).setColor(color);
    }

    private void drawContent(GuiGraphicsExtractor graphics, Sector sector, SectorAnim anim) {
        if (anim.alpha() < 0.08F) return;
        int color = scaleTextAlpha(sector.state() > 0 ? CURRENT : sector.blocked() ? BLOCKED : TEXT, anim.alpha());
        if (sector.hub()) {
            int direction = sector.form() ? -1 : 1;
            double iconY = direction * ((sector.outer() - 11) * anim.scale() + anim.expand() * 0.5);
            graphics.pose().pushMatrix();
            graphics.pose().translate(0.0F, (float) iconY);
            graphics.pose().scale(anim.iconScale(), anim.iconScale());
            graphics.item(sector.icon(), -8, -8);
            graphics.pose().popMatrix();
            int textY = (int) Math.round(direction * (DEAD_ZONE + 8) * anim.scale()) - 4;
            graphics.centeredText(font, sector.title().getString(), 0, textY, color);
            return;
        }
        int middle = ringMiddle();
        if (sector.icon().isEmpty()) {
            caption(graphics, sector.title().getString(), 0, (int) Math.round(middle * anim.scale()) - 4,
                    radius * 4 / 3, 0xffb4bdca, anim.alpha());
            return;
        }
        double angle = (sector.start() + sector.end()) / 2;
        double horizontal = Math.cos(angle);
        double vertical = Math.sin(angle);
        boolean dense = !sector.form() && visiblePhases > 6;
        boolean compact = radius < 90 || dense && radius < 126;
        int size = compact ? 6 : sector.form() && radius < 96 ? 7 : 8;
        int baseReach = middle + 2;
        if (sector.form()) baseReach = Math.max(baseReach, Math.min(83, radius - 14));
        double reach = baseReach * anim.scale() + anim.expand() * 0.55;
        boolean label = !sector.form() && radius >= 80;
        int iconX = (int) Math.round(horizontal * reach);
        int iconY = (int) Math.round(vertical * reach) - (label ? size - 2 : 0);
        float itemScale = (size / 8.0F) * anim.iconScale();
        graphics.pose().pushMatrix();
        graphics.pose().translate(iconX, iconY);
        graphics.pose().scale(itemScale, itemScale);
        graphics.item(sector.icon(), -8, -8);
        graphics.pose().popMatrix();
        if (label) {
            int limit = visiblePhases == 1 ? radius - 30 : (radius - ringInner) * 2 / (dense ? 5 : 4);
            int labelX = iconX + (dense ? (int) Math.round(6 * horizontal) : 0);
            caption(graphics, sector.title().getString(), labelX, iconY + size + 1, limit,
                    sector.state() > 0 ? CURRENT : sector.blocked() ? BLOCKED : TEXT, anim.alpha());
        }
        if (sector.state() != 0) {
            double marker = (sector.inner() + 6) * anim.scale() + anim.expand() * 0.25;
            graphics.centeredText(font, sector.state() > 0 ? "✓" : "!",
                    (int) Math.round(horizontal * marker), (int) Math.round(vertical * marker) - 4, color);
        }
    }

    private void drawLabels(GuiGraphicsExtractor graphics, boolean shift, float openRaw) {
        float labelT = easeOutCubic(Mth.clamp((openRaw - 0.16F) / 0.84F, 0.0F, 1.0F));
        if (labelT < 0.08F) return;
        int slide = (int) Math.round((1.0F - labelT) * 6.0F);
        caption(graphics, current.getString(), 0, -radius - 19 + slide, width - 24, CURRENT, labelT);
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
            caption(graphics, selection + "   ·   " + counter, 0, radius + 4 - slide, width - 24,
                    shift ? PARTIAL : pointed == null ? TEXT : accent(pointed, shift), labelT);
        } else {
            caption(graphics, selection, 0, radius + 5 - slide, width - 24,
                    pointed == null ? TEXT : accent(pointed, shift), labelT);
            if (!counter.isEmpty()) {
                caption(graphics, counter, 0, radius + 17 - slide, width - 24, shift ? PARTIAL : TEXT, labelT);
            }
        }
    }

    private void caption(GuiGraphicsExtractor graphics, String text, int center, int top, int limit, int color, float alpha) {
        if (alpha < 0.08F) return;
        if (font.width(text) > limit) text = font.plainSubstrByWidth(text, limit - font.width("…")) + "…";
        int half = (font.width(text) + 1) / 2;
        if (alpha >= 0.99F) {
            GuiSprite.COMMON_PILL_DARK.draw(graphics, center - half - 4, top - 2, half * 2 + 8, 12);
            graphics.centeredText(font, text, center, top, color);
        } else {
            GuiSprite.COMMON_PILL_DARK.drawTinted(graphics, center - half - 4, top - 2, half * 2 + 8, 12,
                    scaleAlpha(0xFFFFFFFF, alpha));
            graphics.centeredText(font, text, center, top, scaleTextAlpha(color, alpha));
        }
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv;
    }

    private static float easeOutBack(float t, float overshoot) {
        float x = Mth.clamp(t, 0.0F, 1.0F) - 1.0F;
        return 1.0F + (overshoot + 1.0F) * x * x * x + overshoot * x * x;
    }

    private static int scaleAlpha(int argb, float factor) {
        int a = Mth.clamp(Math.round(((argb >>> 24) & 0xFF) * factor), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static int scaleTextAlpha(int argb, float factor) {
        int a = Mth.clamp(Math.round(((argb >>> 24) & 0xFF) * factor), 5, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }
}
