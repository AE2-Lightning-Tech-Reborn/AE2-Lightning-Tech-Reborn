package com.moakiee.ae2lt.ui.machine;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.ArcProcessingConfig;
import com.moakiee.ae2lt.arc.blockentity.ArcSequencerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.FittingText;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibText;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** Native LDLib configuration UI for {@link ArcSequencerBlockEntity} (beat map + 6-face redstone output). */
public final class ArcSequencerUi {
    public static final int GUI_WIDTH = 196;
    public static final int GUI_HEIGHT = 140;
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/arc_sequencer.png");
    private static final Direction[] DISPLAY_ORDER = {
            Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH,
            Direction.UP, Direction.DOWN
    };

    private ArcSequencerUi() {
    }

    public static ModularUI create(ArcSequencerBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, GUI_WIDTH, GUI_HEIGHT)
                .background(TEXTURE, 0, 0);

        ui.toolbarButton(
                () -> Client.modeIcon(host),
                () -> false,
                backwards -> {
                    ArcSchedule cur = host.getSchedule();
                    host.setSchedule(cur.withMode(cur.mode().nextSequencerMode()));
                },
                () -> Client.modeTooltip(host),
                () -> true).setId("scheduleMode");

        if (ui.isClient()) {
            Client.mountHeaderLabels(ui, host);
        }

        // Period decrement / increment buttons
        var periodMinus = new UIElement().setId("periodMinus");
        periodMinus.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0) {
                ArcSchedule s = host.getSchedule();
                if (s.mode() != ArcSchedule.Mode.ALWAYS && s.period() > ArcSchedule.MIN_DEVICE_PERIOD) {
                    host.setSchedule(s.withDevicePeriod(s.period() - 1));
                }
            }
        });
        if (ui.isClient()) {
            Client.decoratePeriodButton(periodMinus, false, host);
        }
        ui.place(periodMinus, 99, 20, 16, 16);

        var periodPlus = new UIElement().setId("periodPlus");
        periodPlus.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0) {
                ArcSchedule s = host.getSchedule();
                if (s.mode() != ArcSchedule.Mode.ALWAYS && s.period() < ArcSchedule.MAX_DEVICE_PERIOD) {
                    host.setSchedule(s.withDevicePeriod(s.period() + 1));
                }
            }
        });
        if (ui.isClient()) {
            Client.decoratePeriodButton(periodPlus, true, host);
        }
        ui.place(periodPlus, 161, 20, 16, 16);

        // 2 rows x 8 columns of 20x20 beat step tiles
        for (int i = 0; i < ArcSchedule.MAX_DEVICE_PERIOD; i++) {
            int step = i;
            int col = i % 8;
            int row = i / 8;
            var tile = new UIElement().setId("step_" + i);
            tile.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0) {
                    ArcSchedule s = host.getSchedule();
                    if (s.mode() != ArcSchedule.Mode.ALWAYS && step < s.period()) {
                        host.setSchedule(s.withToggledStep(step));
                    }
                }
            });
            if (ui.isClient()) {
                Client.decorateStepTile(tile, step, host);
            }
            ui.place(tile, 11 + col * 22, 48 + row * 24, 20, 20);
        }

        // 6 face output toggles: 4 horizontal (E, S, W, N) + 2 vertical (U, D)
        for (int i = 0; i < DISPLAY_ORDER.length; i++) {
            Direction dir = DISPLAY_ORDER[i];
            int bx = i < 4 ? 21 + i * 25 : 132 + (i - 4) * 25;
            var face = new UIElement().setId("face_" + dir.getName());
            face.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0) {
                    host.toggleFace(dir);
                }
            });
            if (ui.isClient()) {
                Client.decorateFaceButton(face, dir, host);
            }
            ui.place(face, bx, 107, 18, 20);
        }

        return ui.build();
    }

    private static final class Client {
        private static final int TILE_W = 20;
        private static final int TILE_H = 20;
        private static final int SPRITE_Y = 152;
        private static final int SPRITE_OFF_U = 0;
        private static final int SPRITE_OFF_HOVER_U = 24;
        private static final int SPRITE_ON_U = 48;
        private static final int SPRITE_ON_HOVER_U = 72;
        private static final int SPRITE_DISABLED_U = 96;
        private static final int SPRITE_EMPTY_U = 120;
        private static final int SPRITE_CURSOR_U = 144;

        private static Component modeLabel(ArcSchedule.Mode mode) {
            return Component.translatable("gui.ae2lt.arc.schedule.mode_" + mode.getSerializedName());
        }

        private static IGuiTexture modeIcon(ArcSequencerBlockEntity host) {
            return LdlibAe2Icons.texture(switch (host.getSchedule().mode()) {
                case ALWAYS -> Icon.REDSTONE_IGNORE;
                case CYCLE_PULSE -> Icon.REDSTONE_PULSE;
                default -> Icon.REDSTONE_HIGH;
            });
        }

        private static List<Component> modeTooltip(ArcSequencerBlockEntity host) {
            ArcSchedule.Mode mode = host.getSchedule().mode();
            return mode == ArcSchedule.Mode.CYCLE_PULSE
                    ? List.of(modeLabel(mode),
                            Component.translatable("gui.ae2lt.arc.schedule.cycle_pulse_hint")
                                    .withStyle(ChatFormatting.GRAY))
                    : List.of(modeLabel(mode));
        }

        private static void mountHeaderLabels(MachineUiBuilder ui, ArcSequencerBlockEntity host) {
            Component title = host.getBlockState().getBlock().getName();
            var header = new UIElement().setAllowHitTest(false).style(s -> s.background(
                    (gui, mouseX, mouseY, x, y, w, h, ticks) -> {
                        var font = Minecraft.getInstance().font;
                        int left = (int) x;
                        int top = (int) y;
                        int textColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
                        LdlibText.drawString(gui, font, FittingText.fit(title.getString(), GUI_WIDTH - 16, font::width),
                                left + 8, top + 6, textColor, false);

                        ArcSchedule sched = host.getSchedule();
                        Component modeText = modeLabel(sched.mode());
                        LdlibText.drawString(gui, font, FittingText.fit(modeText.getString(), 78, font::width),
                                left + 12, top + 26, textColor, false);

                        Component periodLabel = Component.translatable("gui.ae2lt.arc.schedule.period", sched.period());
                        LdlibText.drawString(gui, font, periodLabel,
                                centeredTextX(left + 118, 40, font.width(periodLabel)), top + 26, textColor, false);
                    }));
            ui.place(header, 0, 0, GUI_WIDTH, 40);
        }

        private static void decoratePeriodButton(UIElement button, boolean increment, ArcSequencerBlockEntity host) {
            BooleanSupplier active = () -> {
                ArcSchedule sched = host.getSchedule();
                return sched.mode() != ArcSchedule.Mode.ALWAYS && (increment
                        ? sched.period() < ArcSchedule.MAX_DEVICE_PERIOD
                        : sched.period() > ArcSchedule.MIN_DEVICE_PERIOD);
            };
            Icon icon = increment ? Icon.ARROW_RIGHT : Icon.ARROW_LEFT;
            var bgNormal = LdlibAe2Icons.texture(Icon.TOOLBAR_BUTTON_BACKGROUND);
            var bgHover = LdlibAe2Icons.texture(Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER);
            button.style(s -> s.background((gui, mouseX, mouseY, x, y, w, h, ticks) -> {
                boolean enabled = active.getAsBoolean();
                boolean hover = enabled && button.isHover();
                int yOffset = hover ? 1 : 0;
                (hover ? bgHover : bgNormal).draw(gui, mouseX, mouseY, (int) x, (int) y + yOffset, 16, 16, ticks);
                LdlibAe2Icons.texture(icon, enabled).draw(gui, mouseX, mouseY,
                        (int) x, (int) y + yOffset, 16, 16, ticks);
            }));
            button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0 && active.getAsBoolean()) {
                    UISoundUtils.playButtonClickSound();
                }
            });
            LdlibScreens.tooltip(button, () -> List.of(Component.translatable(
                    increment ? "gui.ae2lt.arc.schedule.period_inc" : "gui.ae2lt.arc.schedule.period_dec")));
        }

        private static void decorateStepTile(UIElement tile, int step, ArcSequencerBlockEntity host) {
            tile.style(s -> s.background((gui, mouseX, mouseY, x, y, w, h, ticks) -> {
                ArcSchedule sched = host.getSchedule();
                int left = (int) x;
                int top = (int) y;
                if (step >= sched.period()) {
                    gui.blit(TEXTURE, left, top, SPRITE_EMPTY_U, SPRITE_Y, TILE_W, TILE_H, 256, 256);
                    return;
                }
                boolean active = sched.mode() != ArcSchedule.Mode.ALWAYS;
                boolean enabled = sched.isStepEnabled(step);
                boolean pressed = active && tile.isHover();
                int yOffset = pressed ? 1 : 0;
                int u;
                if (!active) {
                    u = SPRITE_DISABLED_U;
                } else if (enabled) {
                    u = pressed ? SPRITE_ON_HOVER_U : SPRITE_ON_U;
                } else {
                    u = pressed ? SPRITE_OFF_HOVER_U : SPRITE_OFF_U;
                }
                gui.blit(TEXTURE, left, top + yOffset, u, SPRITE_Y, TILE_W, TILE_H, 256, 256);

                if (active && sched.period() > 0 && sched.currentStep(currentGlobalArcTick()) == step) {
                    gui.blit(TEXTURE, left, top + yOffset, SPRITE_CURSOR_U, SPRITE_Y, TILE_W, TILE_H, 256, 256);
                }

                var font = Minecraft.getInstance().font;
                String label = String.valueOf(step);
                int color = !active ? 0xFF686D82
                        : (enabled ? 0xFF1A3A5C : AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR));
                LdlibText.drawString(gui, font, label,
                        centeredTextX(left, TILE_W, font.width(label)), top + 5 + yOffset, color, false);
            }));
            tile.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                ArcSchedule sched = host.getSchedule();
                if (event.button == 0 && sched.mode() != ArcSchedule.Mode.ALWAYS && step < sched.period()) {
                    UISoundUtils.playButtonClickSound();
                }
            });
        }

        private static void decorateFaceButton(UIElement button, Direction dir, ArcSequencerBlockEntity host) {
            Component shortLabel = Component.translatable("gui.ae2lt.arc.face_short." + dir.getName());
            var bgNormal = LdlibAe2Icons.texture(Icon.TOOLBAR_BUTTON_BACKGROUND);
            var bgFocus = LdlibAe2Icons.texture(Icon.TOOLBAR_BUTTON_BACKGROUND_FOCUS);
            var bgHover = LdlibAe2Icons.texture(Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER);
            button.style(s -> s.background((gui, mouseX, mouseY, x, y, w, h, ticks) -> {
                boolean on = host.isFaceEnabled(dir);
                boolean hovered = button.isHover();
                int yOffset = hovered ? 1 : 0;
                (hovered ? bgHover : on ? bgFocus : bgNormal).draw(
                        gui, mouseX, mouseY, (int) x, (int) y + yOffset, 18, 20, ticks);
                var font = Minecraft.getInstance().font;
                int color = on ? 0xFF1A3A5C : AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
                LdlibText.drawString(gui, font, shortLabel,
                        centeredTextX((int) x, 18, font.width(shortLabel)), (int) y + 5 + yOffset, color, false);
            }));
            button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0) {
                    UISoundUtils.playButtonClickSound();
                }
            });
            LdlibScreens.tooltip(button, () -> List.of(
                    Component.translatable("gui.ae2lt.arc.face." + dir.getName()),
                    Component.translatable(host.isFaceEnabled(dir)
                            ? "gui.ae2lt.arc.face.on" : "gui.ae2lt.arc.face.off")));
        }

        private static long currentGlobalArcTick() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return 0L;
            return mc.level.getGameTime() / ArcProcessingConfig.arcTickInterval();
        }

        private static int centeredTextX(int boxX, int boxW, int textWidth) {
            int inkWidth = Math.max(1, textWidth - 1);
            return boxX + (boxW - inkWidth) / 2;
        }
    }
}
