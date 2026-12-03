package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.AESubScreen;
import appeng.client.gui.widgets.AECheckbox;
import appeng.client.gui.widgets.TabButton;
import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;
import de.mari_023.ae2wtlib.TextConstants;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetMode;

/** WTLib's settings and state, with a pattern-terminal parent rather than a WCT cast. */
public final class TianshuWirelessSettingsScreen extends AESubScreen<
        TianshuWirelessPatternEncodingTermMenu, TianshuWirelessPatternEncodingTermScreen> {
    private final AECheckbox pickBlock;
    private final AECheckbox craftIfMissing;
    private final AECheckbox restock;
    private final AECheckbox magnet;
    private final AECheckbox pickupToME;

    public TianshuWirelessSettingsScreen(TianshuWirelessPatternEncodingTermScreen parent) {
        super(parent, "/screens/wtlib/wireless_terminal_settings.json");
        pickBlock = widgets.addCheckbox("pickBlock", TextConstants.PICK_BLOCK, this::save);
        craftIfMissing = widgets.addCheckbox("craftIfMissing", TextConstants.CRAFT_IF_MISSING, this::save);
        restock = widgets.addCheckbox("restock", TextConstants.RESTOCK, this::save);
        magnet = widgets.addCheckbox("magnet", TextConstants.MAGNET, this::save);
        pickupToME = widgets.addCheckbox("pickupToME", TextConstants.PICKUP_TO_ME, this::save);
        var icon = menu.getHost().getMainMenuIcon();
        widgets.add("back", new TabButton(icon, icon.getHoverName(), ignored -> returnToParent()));
        var settings = menu.getWirelessSettings();
        pickBlock.setSelected(settings.pickBlock());
        craftIfMissing.setSelected(settings.craftIfMissing());
        restock.setSelected(settings.restock());
        magnet.setSelected(settings.magnet());
        pickupToME.setSelected(settings.pickupToME());
        updateEnabled();
    }

    @Override
    public void init() {
        super.init();
        for (var slot : menu.slots) {
            var semantic = menu.getSlotSemantic(slot);
            if (semantic != null) setSlotsHidden(semantic, true);
        }
    }

    private void updateEnabled() {
        craftIfMissing.active = pickBlock.isSelected();
        var mode = menu.getMagnetMode();
        magnet.active = pickupToME.active = mode != MagnetMode.INVALID && mode != MagnetMode.NO_CARD;
    }

    private void save() {
        menu.setWirelessSettings(new TianshuWirelessPatternEncodingTermMenu.WirelessSettings(
                pickBlock.isSelected(), craftIfMissing.isSelected(), restock.isSelected(),
                magnet.isSelected(), pickupToME.isSelected()));
        updateEnabled();
    }
}
