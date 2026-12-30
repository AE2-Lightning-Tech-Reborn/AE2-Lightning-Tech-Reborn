package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibText;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.logic.compute.ComputeTier;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import appeng.client.gui.style.PaletteColor;

/**
 * Shared native LDLib status layout for the Matrix and Tianshu multiblock controllers.
 * Both sides construct the same root and action elements; client-only rendering is isolated in {@link Client}.
 */
public final class MultiblockControllerUi {
    public static final int GUI_WIDTH = 186;
    public static final int GUI_HEIGHT = 220;
    static final int BLUE = 221, RED = 228, AMBER = 235, GREEN = 242;
    private static final int BAR_WIDTH = 150;
    private static final int METRIC_ROWS = 3;
    private static final int METRIC_STEP = 39;

    public record Metric(String label, String value, double fraction, int barV) {
    }

    public record View(ComputeTier tier, Block core, Component name, boolean formed, boolean warning,
            Component issue, List<Metric> metrics, double[] heatMarks, String footer, int footerY) {
    }

    private MultiblockControllerUi() {
    }

    static MachineUiBuilder create(Player player, Component title, String atlasName, int machineIconV,
            Supplier<View> viewSupplier) {
        var texture = ResourceLocation.fromNamespaceAndPath(
                AE2LightningTech.MODID, "textures/guis/" + atlasName + ".png");
        var ui = new MachineUiBuilder(player, GUI_WIDTH, GUI_HEIGHT)
                .background(texture, 0, 0);
        if (ui.isClient()) {
            Client.mount(ui, texture, title, machineIconV, viewSupplier);
        }
        return ui;
    }

    static UIElement sideButton(MachineUiBuilder ui, String id, int x, int y,
            Supplier<String> glyphName, Consumer<ServerPlayer> action, Supplier<List<Component>> tooltip) {
        var button = new UIElement().setId(id);
        button.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0 && ui.player() instanceof ServerPlayer serverPlayer) {
                action.accept(serverPlayer);
            }
        });
        if (ui.isClient()) {
            Client.decorateButton(button, glyphName, tooltip);
        }
        ui.place(button, x, y, 16, 16);
        return button;
    }

    static UIElement previewButton(MachineUiBuilder ui, String id, int x, int y,
            net.minecraft.core.BlockPos pos, net.minecraft.core.Direction defaultFacing,
            net.minecraft.world.level.block.state.properties.Property<net.minecraft.core.Direction> facingProperty,
            Supplier<com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe> recipe,
            Consumer<ServerPlayer> autoBuild) {
        var button = new UIElement().setId(id);
        if (!ui.isClient()) {
            ui.root().onMessage("preview_auto_build", data -> {
                if (ui.player() instanceof ServerPlayer serverPlayer) {
                    autoBuild.accept(serverPlayer);
                }
            });
        } else {
            Client.decoratePreviewButton(ui.root(), button, pos, defaultFacing, facingProperty, recipe);
        }
        ui.place(button, x, y, 16, 16);
        return button;
    }

    static void footerText(MachineUiBuilder ui, Supplier<String> value, int x, int y, int width) {
        if (ui.isClient()) {
            Client.text(ui, value, x, y, width, false);
        }
    }

    static String formatCount(long value) {
        return value == Long.MAX_VALUE ? "∞" : String.format(Locale.ROOT, "%,d", value);
    }

    static String percent(double value) {
        return String.format(Locale.ROOT, "%.1f%%", value * 100.0D);
    }

    /** Client-only drawing helpers, never loaded on a dedicated server. */
    private static final class Client {
        private static int textColor() {
            return AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
        }

        private static void decorateButton(UIElement button, Supplier<String> glyphName,
                Supplier<List<Component>> tooltip) {
            var cache = new java.util.HashMap<String, IGuiTexture>();
            Supplier<IGuiTexture> glyph = () -> cache.computeIfAbsent(glyphName.get(), LdlibToolbarButton::glyph);
            button.style(s -> s.background(LdlibToolbarButton.face(glyph, () -> false)));
            button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0) {
                    com.lowdragmc.lowdraglib2.gui.util.UISoundUtils.playButtonClickSound();
                }
            });
            com.moakiee.ae2lt.client.ldlib.LdlibScreens.tooltip(button, tooltip);
        }

        private static void decoratePreviewButton(UIElement root, UIElement button,
                net.minecraft.core.BlockPos pos, net.minecraft.core.Direction defaultFacing,
                net.minecraft.world.level.block.state.properties.Property<net.minecraft.core.Direction> facingProperty,
                Supplier<com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe> recipe) {
            decorateButton(button, () -> "structure_preview",
                    () -> List.of(Component.translatable("ae2lt.multiblock.gui.preview")));
            button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button != 0) return;
                var mc = Minecraft.getInstance();
                if (mc.level == null) return;
                var state = mc.level.getBlockState(pos);
                var facing = state.hasProperty(facingProperty) ? state.getValue(facingProperty) : defaultFacing;
                if (facing.getAxis() == net.minecraft.core.Direction.Axis.Y) {
                    facing = defaultFacing;
                }
                mc.setScreen(new com.moakiee.ae2lt.client.multiblock.MultiblockPreviewScreen(
                        mc.screen,
                        recipe.get(),
                        pos,
                        facing,
                        () -> root.sendMessage("preview_auto_build", new net.minecraft.nbt.CompoundTag())));
            });
        }

        private static void mount(MachineUiBuilder ui, ResourceLocation texture, Component title, int machineIconV,
                Supplier<View> viewSupplier) {
            var atlas = new LdlibStyleSprite(texture, 256, 256);
            var current = new View[] {viewSupplier.get()};
            ui.onFrame(() -> current[0] = viewSupplier.get());

            text(ui, title::getString, 28, 8, 145, false);
            part(ui, 20, 36, 22, 32, (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                var view = current[0];
                if (view.tier() != null && view.core() != null) {
                    int frameV = switch (view.tier()) {
                        case BASELINE -> 105;
                        case QUANTUM -> 71;
                        case OVERLOAD -> 37;
                        case MULTIDIMENSIONAL -> 3;
                    };
                    atlas.draw(graphics, (int) x, (int) y, 188, frameV, 22, 32);
                }
            });
            part(ui, 23, 44, 16, 16, (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                var view = current[0];
                if (view.tier() != null && view.core() != null) {
                    var sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper()
                            .getParticleIcon(view.core().defaultBlockState());
                    graphics.blit((int) x, (int) y, 0, 16, 16, sprite);
                }
            });
            part(ui, 110, 44, 16, 16, atlas.slice(215, machineIconV, 16, 16));
            part(ui, 56, 56, 8, 8, (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                var view = current[0];
                atlas.draw(graphics, (int) x, (int) y, 216, !view.formed() ? 40 : view.warning() ? 50 : 60, 8, 8);
            });
            text(ui, () -> current[0].name().getString(), 55, 42, 46, false);
            text(ui, () -> {
                var view = current[0];
                return Component.translatable("ae2lt.controller."
                        + (!view.formed() ? "unformed" : view.warning() ? "warning" : "ready")).getString();
            }, 67, 56, 35, false);

            for (int row = 0; row < METRIC_ROWS; row++) {
                int index = row;
                int offset = row * METRIC_STEP;
                Supplier<Metric> metric = () -> {
                    var view = current[0];
                    return view.issue() == null && index < view.metrics().size() ? view.metrics().get(index) : null;
                };
                text(ui, () -> metric.get() == null ? null
                        : Component.translatable(metric.get().label()).getString(), 31, 82 + offset, 136, false);
                text(ui, () -> metric.get() == null ? null : metric.get().value(), 18, 94 + offset, BAR_WIDTH, true);
                part(ui, 18, 104 + offset, BAR_WIDTH, 5, (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                    var bar = metric.get();
                    if (bar == null) return;
                    if (bar.fraction() == Double.POSITIVE_INFINITY) {
                        for (int start = 0; start < BAR_WIDTH; start += 12) {
                            atlas.draw(graphics, (int) x + start, (int) y, 1 + start, bar.barV(),
                                    Math.min(6, BAR_WIDTH - start), 5);
                        }
                    } else if (bar.fraction() > 0) {
                        int fill = Math.clamp(Math.round(BAR_WIDTH * bar.fraction()), 1, BAR_WIDTH);
                        atlas.draw(graphics, (int) x, (int) y, 1, bar.barV(), fill, 5);
                    }
                });
            }
            part(ui, 18, 103, BAR_WIDTH + 1, 7, (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                var view = current[0];
                if (view.issue() == null && view.heatMarks() != null) {
                    for (double edge : view.heatMarks()) {
                        int marker = (int) x + (int) Math.round(BAR_WIDTH * edge);
                        graphics.fill(marker, (int) y, marker + 1, (int) y + 7, 0xFFF2F2F2);
                    }
                }
            });
            text(ui, () -> {
                var view = current[0];
                return view.issue() != null
                        ? Component.translatable("ae2lt.matrix.gui.hint_unformed").getString()
                        : view.footerY() == 195 ? view.footer() : null;
            }, 16, 195, 154, false);
            text(ui, () -> {
                var view = current[0];
                return view.issue() == null && view.footerY() != 195 ? view.footer() : null;
            }, 16, 199, 154, false);
            part(ui, 31, 82, 135, 3 * METRIC_STEP, (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                var view = current[0];
                if (view.issue() != null) {
                    drawIssue(graphics, x, y, view.issue());
                }
            });
        }

        private static void drawIssue(GuiGraphics graphics, float left, float top, Component issue) {
            var font = Minecraft.getInstance().font;
            var lines = font.split(issue, 135);
            int linesPerPanel = Math.max(2, Math.ceilDiv(lines.size(), 3));
            float step = 21F / linesPerPanel;
            float scale = Math.min(1F, step / font.lineHeight);
            for (int index = 0; index < lines.size(); index++) {
                float y = (index / linesPerPanel) * METRIC_STEP + (index % linesPerPanel) * step;
                graphics.pose().pushPose();
                graphics.pose().translate(left, top + y, 0);
                graphics.pose().scale(scale, scale, 1F);
                LDLibFonts.drawText(graphics, font, lines.get(index), 0, 0, textColor(), false);
                graphics.pose().popPose();
            }
        }

        private static void part(MachineUiBuilder ui, int x, int y, int width, int height, IGuiTexture texture) {
            var element = new UIElement().setAllowHitTest(false).style(s -> s.background(texture));
            ui.place(element, x, y, width, height);
        }

        private static void text(MachineUiBuilder ui, Supplier<String> value, int x, int y, int width,
                boolean alignRight) {
            part(ui, x, y, width, 9, (graphics, mouseX, mouseY, left, top, boxWidth, boxHeight, ticks) -> {
                String line = value.get();
                if (line == null || line.isEmpty()) return;
                var font = Minecraft.getInstance().font;
                int lineWidth = font.width(line);
                float scale = Math.min(1F, (float) width / Math.max(1, lineWidth));
                float shift = alignRight ? width - Math.min(width, lineWidth) : 0;
                graphics.pose().pushPose();
                graphics.pose().translate(left + shift, top, 0);
                graphics.pose().scale(scale, scale, 1F);
                LdlibText.drawString(graphics, font, line, 0, 0, textColor(), false);
                graphics.pose().popPose();
            });
        }
    }
}
