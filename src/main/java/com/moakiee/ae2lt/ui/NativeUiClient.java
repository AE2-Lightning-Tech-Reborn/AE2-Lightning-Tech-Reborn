package com.moakiee.ae2lt.ui;

import appeng.client.gui.layout.SlotGridLayout;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import com.lowdragmc.lowdraglib2.gui.texture.ColorBorderTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.math.Size;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

/**
 * Visual-only parts of the native machine UIs. Everything here touches client classes, so it is only ever
 * called behind an {@code isClient()} check and never loaded on a dedicated server.
 */
final class NativeUiClient {
    private static final int SLOT_SIZE = 18;
    private static final int PANEL_PADDING = 5;
    private static final int PANEL_MAX_ROWS = 8;
    private static final LdlibStyleSprite PANEL_ATLAS = new LdlibStyleSprite(
            ResourceLocation.fromNamespaceAndPath("ae2", "textures/guis/extra_panels.png"),
            Size.of(128, 128), 0, 0, 128, 128);
    private static final ColorBorderTexture PANEL_OUTLINE = new ColorBorderTexture(-1, 0xFFF2F2F2);
    static final IGuiTexture SLOT_HOVER = (graphics, mouseX, mouseY, x, y, width, height, ticks) ->
            drawSlotHover(graphics, (int) x, (int) y, (int) width, (int) height);

    private NativeUiClient() {
    }

    static void decorateRemoteReturn(UIElement back) {
        back.style(s -> s.background(LdlibToolbarButton.tabFace(appeng.client.gui.Icon.BACK)));
        back.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0) {
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
        });
        LdlibScreens.tooltip(back, () -> List.of(Component.translatable("ae2lt.management.return_devices")));
    }

    static Object loadStyle(String path) {
        return StyleManager.loadStyleDoc(path);
    }

    /** GUI-local position of {@code semanticId}'s {@code index}-th slot, exactly as AE2 resolves it. */
    static int[] slotPosition(Object style, String semanticId, int index, int guiWidth, int guiHeight) {
        var position = ((ScreenStyle) style).getSlots().get(semanticId);
        if (position == null) {
            throw new IllegalArgumentException("No slot position for " + semanticId);
        }
        var point = position.resolve(new Rect2i(0, 0, guiWidth, guiHeight));
        SlotGridLayout grid = position.getGrid();
        if (grid != null) {
            point = grid.getPosition(point.getX(), point.getY(), index);
        }
        return new int[] {point.getX(), point.getY()};
    }

    static int[] widgetPosition(Object style, String widgetId, int guiWidth, int guiHeight) {
        var point = ((ScreenStyle) style).getWidget(widgetId).resolve(new Rect2i(0, 0, guiWidth, guiHeight));
        return new int[] {point.getX(), point.getY()};
    }

    static Blitter image(Object style, String id) {
        return ((ScreenStyle) style).getImage(id);
    }

    static IGuiTexture sprite(ResourceLocation texture, int atlasWidth, int atlasHeight, int u, int v, int width,
            int height) {
        return new LdlibStyleSprite(texture, atlasWidth, atlasHeight).slice(u, v, width, height);
    }

    static void background(UIElement element, IGuiTexture texture) {
        element.style(s -> s.background(texture));
    }

    static void label(UIElement parent, Component text, int color, int x, int y, int width) {
        LdlibScreens.addLabel(parent, text, color, x, y, width)
                .textStyle(style -> style.textWrap(com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap.NONE));
    }

    static void tooltip(UIElement element, Supplier<List<Component>> lines) {
        LdlibScreens.tooltip(element, lines);
    }

    /** AE2's toolbar look, a click sound for both mouse buttons and a hover tooltip. */
    static void decorateSideButton(UIElement button, Supplier<IGuiTexture> glyph, BooleanSupplier selected,
            Supplier<List<Component>> tooltip) {
        button.style(s -> s.background(LdlibToolbarButton.face(glyph, selected)));
        button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0 || event.button == 1) {
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
        });
        LdlibScreens.tooltip(button, tooltip);
    }

    /** Empty-slot artwork, drawn at 16x16 by ItemSlot's native slot overlay. */
    static IGuiTexture emptySlotIcon(@org.jetbrains.annotations.Nullable ResourceLocation sprite,
            @org.jetbrains.annotations.Nullable String ae2Icon) {
        // The ae2lt hints are plain 16x16 PNGs under textures/ (the block-atlas sprite id minus the prefix).
        return ae2Icon != null
                ? com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons.texture(appeng.client.gui.Icon.valueOf(ae2Icon))
                : sprite == null ? IGuiTexture.EMPTY : new LdlibStyleSprite(
                        sprite.withPrefix("textures/").withSuffix(".png"), 16, 16).full();
    }

    static void drawSlotHover(net.minecraft.client.gui.GuiGraphics graphics, int left, int top,
            int width, int height) {
        int right = left + width;
        int bottom = top + height;
        int outline = 0xffdaffff;
        graphics.hLine(left, right, top - 1, outline);
        graphics.hLine(left - 1, right, bottom, outline);
        graphics.vLine(left - 1, top - 2, bottom, outline);
        graphics.vLine(right, top - 2, bottom, outline);
        graphics.fill(left, top, right, bottom, 0x669cd3ff);
    }

    static ItemSlot patternSlotElement() {
        return new ItemSlot() {
            @Override
            protected void drawItemStack(com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext context,
                    net.minecraft.world.item.ItemStack stack) {
                var shown = stack;
                if (!net.minecraft.client.gui.screens.Screen.hasShiftDown()
                        && stack.getItem() instanceof appeng.crafting.pattern.EncodedPatternItem<?> encoded) {
                    var output = encoded.getOutput(stack);
                    if (!output.isEmpty()) {
                        shown = output;
                    }
                }
                super.drawItemStack(context, shown);
            }
        };
    }

    static ItemSlot machineStackElement() {
        return new ItemSlot() {
            @Override
            protected void drawItemStack(com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext context,
                    net.minecraft.world.item.ItemStack stack) {
                super.drawItemStack(context, stack.copyWithCount(1));
                com.moakiee.ae2lt.client.gui.LargeStackCountRenderer.renderCountAt(
                        context.graphics, Minecraft.getInstance().font, 0, 0, stack.getCount());
            }

            @Override
            public List<Component> getFullTooltipTexts(boolean includeItem) {
                var lines = new java.util.ArrayList<Component>();
                if (includeItem) {
                    lines.addAll(com.lowdragmc.lowdraglib2.gui.util.DrawerHelper.getItemToolTip(getValue()));
                }
                lines.addAll(getStyle().tooltips().asList());
                com.moakiee.ae2lt.client.gui.LargeStackCountRenderer.appendCountTooltip(lines, getValue().getCount());
                return lines;
            }
        };
    }

    static IGuiTexture helpIcon() {
        return com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons.texture(appeng.client.gui.Icon.HELP);
    }

    static List<Component> helpTooltip() {
        return List.of(appeng.core.localization.ButtonToolTips.OpenGuide.text(),
                appeng.core.localization.ButtonToolTips.OpenGuideDetail.text());
    }

    /**
     * The guide page for a machine, found as {@code AEBaseScreen#getHelpTopic} does: the screen style's
     * {@code helpTopic} first, then the guide's item index entry for the block. Null when there is none.
     */
    static @org.jetbrains.annotations.Nullable Object helpTopic(net.minecraft.world.level.block.entity.BlockEntity be,
            @org.jetbrains.annotations.Nullable Object style) {
        if (style != null) {
            String topic = ((ScreenStyle) style).getHelpTopic();
            if (topic != null) {
                int separator = topic.indexOf('#');
                String fragment = separator == -1 ? null : topic.substring(separator + 1);
                String page = separator == -1 ? topic : topic.substring(0, separator);
                try {
                    return new guideme.PageAnchor(appeng.core.AppEng.makeId(page), fragment);
                } catch (Exception ignored) {
                    // Fall back to the item index below, as AE2 does after logging.
                }
            }
        }
        var index = appeng.core.AppEngClient.instance().getGuide().getIndex(guideme.indices.ItemIndex.class);
        var blockId = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock());
        return index.get(blockId);
    }

    static void openHelp(net.minecraft.world.entity.player.Player player, @org.jetbrains.annotations.Nullable Object topic) {
        if (topic instanceof guideme.PageAnchor anchor) {
            guideme.GuidesCommon.openGuide(player, appeng.items.tools.GuideItem.GUIDE_ID, anchor);
        }
    }

    /**
     * Where the vanilla container screen puts the GUI: integer division, rounded down. LDLib centres the root by
     * float layout, so an odd leftover space left it half a GUI pixel lower or further right than AE2's menus.
     * This moves the pages by the measured difference.
     */
    static void alignToVanilla(UIElement root, int guiWidth, int guiHeight, UIElement page) {
        var window = Minecraft.getInstance().getWindow();
        float dx = (float) Math.floor((window.getGuiScaledWidth() - guiWidth) / 2.0D) - root.getPositionX();
        float dy = (float) Math.floor((window.getGuiScaledHeight() - guiHeight) / 2.0D) - root.getPositionY();
        page.layout(layout -> layout.left(dx).top(dy));
    }

    /**
     * The upgrade panel's frame for {@code count} slots, laid out like AE2's {@code UpgradesPanel}: slots fill
     * columns of up to eight, with the border art on the outer edges and the inner-corner patch where a
     * shorter last column meets a taller one. {@code panel} is positioned at the panel origin.
     */
    static void upgradePanelFrame(UIElement panel, int count) {
        int rightPaddingStart = count - PANEL_MAX_ROWS;
        for (int column = 0; column * PANEL_MAX_ROWS < count; column++) {
            int firstSlot = column * PANEL_MAX_ROWS;
            int rows = Math.min(PANEL_MAX_ROWS, count - firstSlot);
            int lastRow = rows - 1;
            slotRows(panel, column, rows, 0, 1, rightPaddingStart);
            if (rows > 1) {
                int split = Math.clamp(rightPaddingStart - firstSlot, 1, lastRow);
                slotRows(panel, column, rows, 1, split, rightPaddingStart);
                slotRows(panel, column, rows, split, lastRow, rightPaddingStart);
                slotRows(panel, column, rows, lastRow, rows, rightPaddingStart);
            }
            if (column > 0 && rows < PANEL_MAX_ROWS) {
                tile(panel, PANEL_ATLAS.slice(12, 33, SLOT_SIZE, SLOT_SIZE),
                        PANEL_PADDING + column * SLOT_SIZE, PANEL_PADDING + rows * SLOT_SIZE, SLOT_SIZE, SLOT_SIZE);
            }
        }
        tile(panel, PANEL_OUTLINE, 0, PANEL_PADDING, PANEL_PADDING + 13, count * SLOT_SIZE);
    }

    private static void slotRows(UIElement panel, int column, int rows, int start, int end, int rightPaddingStart) {
        if (start >= end) {
            return;
        }
        int left = column == 0 ? PANEL_PADDING : 0;
        int top = start == 0 ? PANEL_PADDING : 0;
        int bottom = end == rows ? 7 : 0;
        int right = column * PANEL_MAX_ROWS + start >= rightPaddingStart ? PANEL_PADDING : 0;
        int width = SLOT_SIZE + left + right;
        int tileHeight = SLOT_SIZE + top + bottom;
        int height = (end - start) * SLOT_SIZE + top + bottom;
        for (int offsetY = 0; offsetY < height; offsetY += tileHeight) {
            int blockHeight = Math.min(tileHeight, height - offsetY);
            tile(panel, PANEL_ATLAS.slice(PANEL_PADDING - left, PANEL_PADDING - top, width, blockHeight),
                    PANEL_PADDING + column * SLOT_SIZE - left, PANEL_PADDING + start * SLOT_SIZE - top + offsetY,
                    width, blockHeight);
        }
    }

    private static void tile(UIElement parent, IGuiTexture texture, int x, int y, int width, int height) {
        var element = LdlibScreens.at(new UIElement().setAllowHitTest(false), x, y, width, height);
        element.style(s -> s.background(texture));
        parent.addChild(element);
    }

    /** Draws every text entry of the style the way {@code AEBaseScreen} does; {@code overrides} replace content. */
    static void styleTexts(UIElement root, Object style, int guiWidth, int guiHeight,
            java.util.Map<String, Supplier<Component>> overrides) {
        var screenStyle = (ScreenStyle) style;
        var element = LdlibScreens.at(new UIElement().setAllowHitTest(false), 0, 0, guiWidth, guiHeight);
        element.style(s -> s.background((graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            var font = Minecraft.getInstance().font;
            var bounds = new Rect2i(0, 0, guiWidth, guiHeight);
            for (var entry : screenStyle.getText().entrySet()) {
                var text = entry.getValue();
                int color = screenStyle.getColor(text.getColor()).toARGB();
                var origin = text.getPosition().resolve(bounds);
                float scale = text.getScale();
                Component content = text.getText();
                var override = overrides.get(entry.getKey());
                if (override != null) {
                    content = override.get().copy().withStyle(content.getStyle());
                }
                var lines = text.getMaxWidth() <= 0
                        ? java.util.List.of(content.getVisualOrderText())
                        : font.split(content, text.getMaxWidth());
                int lineY = origin.getY();
                for (var line : lines) {
                    int lineWidth = font.width(line);
                    int lineX = origin.getX();
                    if (text.getAlign() == appeng.client.gui.style.TextAlignment.CENTER) {
                        lineX -= Math.round(lineWidth * scale) / 2;
                    } else if (text.getAlign() == appeng.client.gui.style.TextAlignment.RIGHT) {
                        lineX -= Math.round(lineWidth * scale);
                    }
                    var pose = graphics.pose();
                    pose.pushPose();
                    pose.translate(x + lineX, y + lineY, 0);
                    if (scale != 1) {
                        pose.scale(scale, scale, 1);
                    }
                    com.lowdragmc.lowdraglib2.gui.LDLibFonts.drawText(graphics, font, line, 0, 0, color, false);
                    pose.popPose();
                    lineY += Math.round(scale * font.lineHeight);
                }
            }
        }));
        root.addChild(element);
    }

    static int[] widgetSize(Object style, String widgetId) {
        var widget = ((ScreenStyle) style).getWidget(widgetId);
        return new int[] {widget.getWidth(), widget.getHeight()};
    }

    /** Draws the style's {@code toolbox} image over {@code panel}, as AE2's toolbox panel does. */
    static void toolboxPanel(UIElement panel, Object style) {
        var sprite = LdlibStyleSprite.from(((ScreenStyle) style).getImage("toolbox"));
        var size = widgetSize(style, "toolbox");
        panel.style(s -> s.background((graphics, mouseX, mouseY, x, y, width, height, ticks) ->
                sprite.draw(graphics, (int) x, (int) y, size[0], size[1], 0, 0, sprite.width(), sprite.height())));
    }

    /** Escape and the inventory key step back from the output page first, and only then close the GUI. */
    static void handleCloseKeys(MachineUiBuilder builder, com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent event) {
        var minecraft = Minecraft.getInstance();
        boolean escape = event.keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
        boolean inventory = minecraft.options.keyInventory.matches(event.keyCode, event.scanCode);
        if (!escape && !inventory) {
            return;
        }
        event.stopPropagation();
        if (builder.outputPageShown()) {
            builder.showOutputPage(false);
        } else if (minecraft.player != null) {
            minecraft.player.closeContainer();
        }
    }

    static void decorateTab(UIElement element, Component label) {
        element.style(s -> s.background(LdlibToolbarButton.tabFace(appeng.client.gui.Icon.BACK)));
        playClickSound(element);
        LdlibScreens.tooltip(element, () -> List.of(label));
    }

    static void decorateSmallButton(UIElement element, Component label) {
        var icon = com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons.texture(appeng.client.gui.Icon.S_CLEAR);
        element.style(s -> s.background(icon));
        playClickSound(element);
        LdlibScreens.tooltip(element, () -> List.of(label));
    }

    /** A side button of the output page: toolbar frame (lit when enabled) with the neighbouring block drawn on it. */
    static void decorateOutputSide(UIElement button, Supplier<net.minecraft.world.item.ItemStack> display,
            BooleanSupplier selected, Supplier<List<Component>> tooltip) {
        IGuiTexture item = (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            var stack = display.get();
            if (!stack.isEmpty()) {
                graphics.renderItem(stack, (int) x, (int) y, 0, 3);
            }
        };
        button.style(s -> s.background(LdlibToolbarButton.face(() -> item, selected)));
        playClickSound(button);
        LdlibScreens.tooltip(button, tooltip);
    }

    /** The block (or cable part) on the given side of a machine, for the output page icons. */
    static net.minecraft.world.item.ItemStack sideDisplay(appeng.blockentity.AEBaseBlockEntity host,
            appeng.api.orientation.RelativeSide relative) {
        var level = host.getLevel();
        if (level == null) {
            return net.minecraft.world.item.ItemStack.EMPTY;
        }
        var direction = host.getOrientation().getSide(relative);
        var pos = host.getBlockPos().relative(direction);
        var tile = level.getBlockEntity(pos);
        if (tile instanceof appeng.blockentity.networking.CableBusBlockEntity cable) {
            var part = cable.getPart(direction.getOpposite());
            if (part != null) {
                return new net.minecraft.world.item.ItemStack(part.getPartItem());
            }
        }
        return new net.minecraft.world.item.ItemStack(level.getBlockState(pos).getBlock());
    }

    static void playClickSound(UIElement element) {
        element.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0 || event.button == 1) {
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
        });
    }

    /** The style's named image as a texture, with its pixel size. */
    static Object[] imageSprite(Object style, String imageId) {
        var sprite = LdlibStyleSprite.from(((ScreenStyle) style).getImage(imageId));
        return new Object[] {sprite.full(), sprite.width(), sprite.height()};
    }

    static IGuiTexture itemTexture(net.minecraft.world.item.ItemStack stack) {
        return new com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture(stack);
    }

    static Runnable decorateFluidTank(UIElement tank, int width, int height,
            Supplier<net.neoforged.neoforge.fluids.FluidStack> fluidSupplier,
            java.util.function.IntSupplier capacitySupplier, String amountTooltip, UIElement... overlays) {
        var displayed = new net.neoforged.neoforge.fluids.FluidStack[] {
                net.neoforged.neoforge.fluids.FluidStack.EMPTY};
        var fill = LdlibScreens.pixelProgress(com.lowdragmc.lowdraglib2.gui.ui.data.FillDirection.DOWN_TO_UP, height);
        fill.setAllowHitTest(false);
        fill.barContainer(element -> element.setAllowHitTest(false));
        fill.barBackground.setAllowHitTest(false);
        fill.bar(element -> {
            element.setAllowHitTest(false);
            element.style(style -> style.background((graphics, mouseX, mouseY, left, top, barWidth, barHeight, ticks) -> {
                if (!displayed[0].isEmpty() && barHeight > 0) {
                    com.lowdragmc.lowdraglib2.gui.util.DrawerHelper.drawFluidForGui(
                            graphics, displayed[0], left, top, barWidth, Math.round(barHeight), -1);
                }
            }));
        });
        tank.addChild(LdlibScreens.at(fill, 0, 0, width, height));
        tank.addChildren(overlays);
        LdlibScreens.tooltip(tank, () -> fluidTankTooltip(fluidSupplier.get(), capacitySupplier.getAsInt(), amountTooltip));
        return () -> {
            displayed[0] = fluidSupplier.get();
            int capacity = Math.max(1, capacitySupplier.getAsInt());
            fill.setProgress(displayed[0].isEmpty() ? 0
                    : Math.round(fill.getMaxValue() * (double) displayed[0].getAmount() / capacity));
        };
    }

    static UIElement crystalCatalyzerTankTicks(int width, int height) {
        var atlas = new LdlibStyleSprite(
                ResourceLocation.fromNamespaceAndPath("ae2lt", "textures/guis/crystal_catalyzer.png"), 256, 256);
        var overlay = new UIElement().setAllowHitTest(false);
        addTankTicks(overlay, atlas, 26, 18, 39, 3, new int[] {21, 31, 41, 51, 61});
        addTankTicks(overlay, atlas, 26, 18, 37, 5, new int[] {26, 36, 46, 56, 66});
        return LdlibScreens.at(overlay, 0, 0, width, height);
    }

    private static void addTankTicks(UIElement overlay, LdlibStyleSprite atlas, int tankX, int tankY,
            int srcX, int width, int[] sourceRows) {
        for (int srcY : sourceRows) {
            var tick = new UIElement().setAllowHitTest(false)
                    .style(style -> style.background(atlas.slice(srcX, srcY, width, 1)));
            overlay.addChild(LdlibScreens.at(tick, srcX - tankX, srcY - tankY, width, 1));
        }
    }

    private static List<Component> fluidTankTooltip(net.neoforged.neoforge.fluids.FluidStack fluid, int capacity,
            String amountTooltip) {
        var lines = new java.util.ArrayList<Component>();
        if (fluid.isEmpty()) {
            lines.add(Component.translatable(amountTooltip, 0, capacity)
                    .withStyle(appeng.core.localization.Tooltips.NUMBER_TEXT));
        } else {
            lines.add(fluid.getHoverName());
            lines.add(Component.empty());
            lines.add(Component.translatable(amountTooltip, fluid.getAmount(), capacity)
                    .withStyle(appeng.core.localization.Tooltips.NUMBER_TEXT));
            lines.add(Component.empty());
            lines.add(Component.literal(fluidModDisplayName(fluid))
                    .withStyle(net.minecraft.ChatFormatting.BLUE, net.minecraft.ChatFormatting.ITALIC));
        }
        lines.add(Component.empty());
        lines.add(Component.translatable("ae2lt.gui.fluid_tank.action.insert")
                .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("ae2lt.gui.fluid_tank.action.extract")
                .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("ae2lt.gui.fluid_tank.action.clear")
                .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static String fluidModDisplayName(net.neoforged.neoforge.fluids.FluidStack fluid) {
        var key = fluid.getFluid() == net.minecraft.world.level.material.Fluids.EMPTY
                ? null
                : fluid.getFluid().builtInRegistryHolder().key().location();
        if (key == null) return "Minecraft";
        var namespace = key.getNamespace();
        if ("c".equals(namespace)) return "Common";
        return net.neoforged.fml.ModList.get()
                .getModContainerById(namespace)
                .map(container -> container.getModInfo().getDisplayName())
                .orElseGet(() -> namespace.replace('_', ' '));
    }
}
