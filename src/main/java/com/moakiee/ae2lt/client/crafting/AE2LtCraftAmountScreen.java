package com.moakiee.ae2lt.client.crafting;

import appeng.client.gui.Icon;
import appeng.client.gui.NumberEntryType;
import appeng.client.gui.implementations.AESubScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.core.localization.GuiText;
import appeng.menu.me.crafting.CraftAmountMenu;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.moakiee.ae2lt.client.ldlib.LdlibAeScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibAmountInput;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.crafting.big.BigAmountMenu;
import com.moakiee.ae2lt.network.tianshu.ConfirmBigAmountPacket;
import com.moakiee.thunderbolt.core.storage.big.BigAmounts;
import java.math.BigInteger;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Crafts with the existing AE2 amount menu and a native LDLib editor. */
public final class AE2LtCraftAmountScreen extends LdlibAeScreen<CraftAmountMenu> {
    private static final BigInteger INT_MAX = BigInteger.valueOf(Integer.MAX_VALUE);
    private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);
    private static final BigInteger BIG_MAX = BigInteger.ONE.shiftLeft(BigAmounts.MAX_BITS).subtract(BigInteger.ONE);
    private final BigAmountMenu options;
    private LdlibAmountInput amount;
    private Button next;
    private String restored = "";

    public AE2LtCraftAmountScreen(CraftAmountMenu menu, Component title, ScreenStyle style) {
        super(menu, menu.getPlayerInventory(), title, style);
        options = (BigAmountMenu) menu;
    }

    @Override
    protected void init() {
        LdlibAmountInput.release(amount);
        super.init();
        var screen = new Rect2i(0, 0, imageWidth, imageHeight);
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(l -> l.width(imageWidth).height(imageHeight));
        installBackground(root);
        var target = menu.getWhatToCraft();
        var previous = amount;
        amount = new LdlibAmountInput(root, style, screen, "amountToCraft", "amountToCraftInput",
                target == null ? NumberEntryType.UNITLESS : NumberEntryType.of(target.what()), 1,
                this::maximum, true, BigInteger.valueOf(target == null ? 1 : Math.max(1L, target.amount())));
        amount.restoreDraft(previous);

        next = new Button();
        next.setId("amountConfirm");
        LdlibForm.styleButton(next, () -> (hasShiftDown() ? GuiText.Start : GuiText.Next).text(), this::confirm);
        var nextStyle = style.getWidget("next");
        var nextPos = nextStyle.resolve(screen);
        root.addChild(LdlibScreens.at(next, nextPos.getX(), nextPos.getY(), nextStyle.getWidth(), nextStyle.getHeight()));
        var backStyle = style.getWidget("back");
        var back = backStyle.resolve(screen);
        root.addChild(LdlibScreens.at(LdlibToolbarButton.sideTab(Icon.BACK, AESubScreen::goBack,
                menu.getHost().getMainMenuIcon().getHoverName()), back.getX(), back.getY(), backStyle.getWidth(), backStyle.getHeight()));

        amount.attach(LdlibScreens.embed(this, root, this::addRenderableWidget), this::setInitialFocus);
    }

    private BigInteger maximum() {
        return options.ae2lt$bigAvailable() ? BIG_MAX : options.ae2lt$longAvailable() ? LONG_MAX : INT_MAX;
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        String initial = options.ae2lt$initialAmount();
        if (options.ae2lt$longAvailable() && !initial.isEmpty() && !initial.equals(restored)) {
            amount.setAmount(new BigInteger(initial));
            amount.field().setSelection(0, amount.field().getValue().length());
            restored = initial;
        }
        next.setActive(amount.amount() != null);
    }

    private void confirm() {
        var quantity = amount.amount();
        if (quantity == null || menu.getWhatToCraft() == null) return;
        if (quantity.compareTo(INT_MAX) <= 0) {
            menu.confirm(quantity.intValueExact(), amount.startsWithEquals(), hasShiftDown());
        } else {
            PacketDistributor.sendToServer(new ConfirmBigAmountPacket(
                    menu.containerId, quantity, amount.startsWithEquals(), hasShiftDown()));
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        amount.prepareMouseClick(x, y);
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        return amount.mouseScrolled(x, y, scrollX, scrollY) || super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return amount.keyPressed(key, scan, modifiers, this::confirm) || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void removed() {
        try {
            LdlibAmountInput.release(amount);
        } finally {
            super.removed();
        }
    }
}
