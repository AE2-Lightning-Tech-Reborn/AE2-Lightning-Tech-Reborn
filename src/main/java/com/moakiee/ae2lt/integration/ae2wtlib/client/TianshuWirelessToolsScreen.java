package com.moakiee.ae2lt.integration.ae2wtlib.client;

import java.util.List;

import appeng.client.gui.Icon;
import appeng.menu.SlotSemantics;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibCheckbox;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessPage;
import com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu;
import de.mari_023.ae2wtlib.AE2wtlibAdditionalComponents;
import de.mari_023.ae2wtlib.api.AE2wtlibComponents;
import de.mari_023.ae2wtlib.api.TextConstants;
import de.mari_023.ae2wtlib.api.gui.AE2wtlibSlotSemantics;
import de.mari_023.ae2wtlib.networking.TerminalSettingsPacket;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetMode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** WT's settings/trash layouts bound to the current terminal container, preserving all work inputs. */
final class TianshuWirelessToolsScreen extends LdlibAeSubScreen<TianshuWirelessCraftingTermMenu, TianshuEnhancedWirelessCraftingScreen> {
    private final TianshuEnhancedWirelessCraftingMenu features;
    private final WirelessPage page;

    TianshuWirelessToolsScreen(TianshuEnhancedWirelessCraftingScreen parent, WirelessPage page) {
        super(parent, switch (page) {
            case SETTINGS -> "/screens/wtlib/wireless_terminal_settings.json";
            case TRASH -> "/screens/wtlib/trash.json";
            default -> throw new IllegalArgumentException("Not a settings/trash page: " + page);
        });
        this.page = page;
        features = parent.features();
        features.setWirelessPage(page);
    }

    @Override
    protected void init() {
        releaseMountedUi();
        super.init();

        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        var back = LdlibToolbarButton.sideTab(Icon.BACK, this::returnToParent,
                menu.getHost().getMainMenuIcon().getHoverName());
        back.setFocusable(true);
        var idleFace = LdlibToolbarButton.tabFace(Icon.BACK);
        var focusFrame = LdlibAe2Icons.texture(Icon.TAB_BUTTON_BACKGROUND_FOCUS);
        var glyph = LdlibAe2Icons.texture(Icon.BACK);
        back.style(s -> s.background(LdlibScreens.either(back::isFocused,
                (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                    focusFrame.draw(graphics, mouseX, mouseY, x, y, 22, 22, ticks);
                    glyph.draw(graphics, mouseX, mouseY, x + 2, y + 1, 16, 16, ticks);
                }, idleFace)));
        back.addEventListener(UIEvents.KEY_DOWN, event -> {
            if (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER
                    || event.keyCode == GLFW.GLFW_KEY_SPACE) {
                event.stopPropagation();
                returnToParent();
            }
        });
        place(root, "back", back, 22);
        if (page == WirelessPage.SETTINGS) {
            addSettings(root);
        }
        mountUi(root);
    }

    private void place(UIElement root, String id, UIElement control, int defaultHeight) {
        var bounds = style.getWidget(id);
        var position = bounds.resolve(new Rect2i(0, 0, imageWidth, imageHeight));
        int width = bounds.getWidth() == 0 && id.equals("back") ? 22 : bounds.getWidth();
        int height = bounds.getHeight() == 0 ? defaultHeight : bounds.getHeight();
        control.setId(id);
        root.addChild(LdlibScreens.at(control, position.getX(), position.getY(), width, height));
    }

    private Toggle checkbox(UIElement root, String id, Component label, boolean selected) {
        var toggle = LdlibCheckbox.create(style, label);
        toggle.setOn(selected, false);
        place(root, id, toggle, 14);
        return toggle;
    }

    private void addSettings(UIElement root) {
        var stack = menu.getWirelessHost().getItemStack();
        var mode = stack.getOrDefault(AE2wtlibAdditionalComponents.MAGNET_SETTINGS, MagnetMode.OFF);
        var pickBlock = checkbox(root, "pickBlock", TextConstants.PICK_BLOCK,
                stack.getOrDefault(AE2wtlibComponents.PICK_BLOCK, false));
        var craftIfMissing = checkbox(root, "craftIfMissing", TextConstants.CRAFT_IF_MISSING,
                stack.getOrDefault(AE2wtlibComponents.CRAFT_IF_MISSING, false));
        var restock = checkbox(root, "restock", TextConstants.RESTOCK,
                stack.getOrDefault(AE2wtlibComponents.RESTOCK, false));
        var magnet = checkbox(root, "magnet", TextConstants.MAGNET, mode.magnet());
        var pickupToME = checkbox(root, "pickupToME", TextConstants.PICKUP_TO_ME, mode.pickupToME());
        craftIfMissing.setActive(pickBlock.isOn());
        magnet.setActive(features.hasMagnetCard());
        pickupToME.setActive(features.hasMagnetCard());

        for (var toggle : List.of(pickBlock, craftIfMissing, restock, magnet, pickupToME)) {
            toggle.setOnToggleChanged(ignored -> {
                craftIfMissing.setActive(pickBlock.isOn());
                var locator = menu.getWirelessHost().getLocator();
                if (locator != null) {
                    PacketDistributor.sendToServer(new TerminalSettingsPacket(locator,
                            pickBlock.isOn(), restock.isOn(), magnet.isOn(), pickupToME.isOn(), craftIfMissing.isOn()));
                }
            });
        }
    }

    @Override protected void onReturnToParent() {
        features.setWirelessPage(WirelessPage.MAIN);
        super.onReturnToParent();
    }
    @Override protected boolean shouldAddToolbar() { return false; }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) { returnToParent(); return true; }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override protected void updateBeforeRender() {
        super.updateBeforeRender();
        for (var slot : menu.slots) {
            var semantic = menu.getSlotSemantic(slot);
            if (semantic != null) setSlotsHidden(semantic, page != WirelessPage.TRASH
                    || semantic != SlotSemantics.PLAYER_INVENTORY && semantic != SlotSemantics.PLAYER_HOTBAR
                            && semantic != AE2wtlibSlotSemantics.TRASH);
        }
    }

    @Override public void drawFG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        if (page == WirelessPage.TRASH) setTextContent("title", TextConstants.TRASH.copy().append(" · ")
                .append(Component.translatable("ae2lt.tianshu.wireless.trash_notice")));
        super.drawFG(graphics, offsetX, offsetY, mouseX, mouseY);
    }
}
