package com.moakiee.ae2lt.client.ae2wtlib;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import appeng.client.gui.AEBaseScreen;

import com.moakiee.ae2lt.client.frequency.FrequencyBindingClient;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.mixin.client.AEBaseScreenAccessor;
import com.moakiee.ae2lt.mixin.client.VerticalButtonBarAccessor;

import de.mari_023.ae2wtlib.api.terminal.IUniversalTerminalCapable;
import de.mari_023.ae2wtlib.api.terminal.WTMenuHost;

/**
 * Reserves the frequency-card control's position in AE2WTLib's native left toolbar.
 * LDLib owns the control; the screen capability includes native, externally registered
 * and universal wireless terminals.
 */
public final class FrequencyTerminalButton {

    private FrequencyTerminalButton() {
    }

    public static boolean shouldInject(AEBaseScreen<?> screen) {
        if (!ModList.get().isLoaded("ae2wtlib")) {
            return false;
        }

        return findTerminalHost(screen) != null;
    }

    @Nullable
    static WTMenuHost findTerminalHost(Object screen) {
        if (!(screen instanceof IUniversalTerminalCapable terminalScreen)) {
            return null;
        }

        try {
            return terminalScreen.getHost();
        } catch (ClassCastException ignored) {
            // AE2CS shares this interface between wired and wireless screens, but
            // its wired screen casts a terminal part to WTMenuHost inside getHost().
            return null;
        }
    }

    public static ToolbarButtons addToToolbar(AEBaseScreen<?> screen) {
        var toolbar = ((AEBaseScreenAccessor) screen).ae2lt$getVerticalToolbar();
        var buttons = new ToolbarButtons(new FrequencyBindingClient.ToolbarSlot(screen));
        var toolbarButtons = ((VerticalButtonBarAccessor) toolbar).ae2lt$getButtons();
        int insertionIndex = toolbarButtons.size();
        for (int i = 0; i < toolbarButtons.size(); i++) {
            // AE2WTLib 19.5's package-private selector reserves no toolbar space
            // when always visible. Keep our button above its expanding panel.
            // Match by name to remain compatible with the bundled 19.4 API.
            if (toolbarButtons.get(i).getClass().getName().equals(
                    "de.mari_023.ae2wtlib.api.terminal.TerminalSelectionButton")) {
                insertionIndex = i;
                break;
            }
        }
        toolbarButtons.add(insertionIndex, buttons.configureButton());
        buttons.update(screen);
        return buttons;
    }

    private static ItemStack findInstalledFrequencyCard(AEBaseScreen<?> screen) {
        var host = findTerminalHost(screen);
        if (host == null) {
            return ItemStack.EMPTY;
        }

        // AE2WTLib disables upgrade menu slots that are outside the scrolling
        // panel's visible window. AppEngSlot#getItem then reports EMPTY even
        // though the backing upgrade inventory still contains the card, so the
        // toolbar must inspect the terminal host rather than presentation slots.
        var upgrades = host.getUpgrades();
        for (int slot = 0; slot < upgrades.size(); slot++) {
            var stack = upgrades.getStackInSlot(slot);
            if (stack.getItem() instanceof OverloadedFrequencyCardItem) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    public record ToolbarButtons(FrequencyBindingClient.ToolbarSlot configureButton) {
        public void update(AEBaseScreen<?> screen) {
            var card = findInstalledFrequencyCard(screen);
            configureButton.setVisibility(!card.isEmpty());
        }
    }
}
