package com.moakiee.ae2lt.client.ldlib;

import appeng.api.config.FullnessMode;
import appeng.api.config.FuzzyMode;
import appeng.api.config.OperationMode;
import appeng.api.config.RedstoneMode;
import appeng.client.gui.Icon;
import appeng.core.localization.ButtonToolTips;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.network.OpenFrequencyMenuPacket;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Shared toolbar visuals and the LDLib actions used by the Provider screens. */
public final class LdlibMachineButtons {
    // Native menus also request visuals on the server; only the client reads these textures.
    private static final class Glyphs {
        private static final IGuiTexture FREQUENCY = LdlibToolbarButton.glyph("frequency_select");
        private static final IGuiTexture PAGE = LdlibToolbarButton.glyph("page_navigation");
    }

    private LdlibMachineButtons() {
    }

    /** Client-read presentation, independent of server effects and client navigation. */
    public record Visuals(Supplier<IGuiTexture> glyph, BooleanSupplier selected,
            Supplier<List<Component>> tooltip) {
    }

    public static Visuals frequencyVisuals(boolean card) {
        return new Visuals(() -> Glyphs.FREQUENCY, () -> false,
                () -> List.of(Component.translatable(
                        card ? "ae2lt.gui.button.open_frequency_card" : "ae2lt.gui.frequency.bind")));
    }

    public static Visuals configureVisuals(Component label) {
        return new Visuals(() -> LdlibAe2Icons.texture(Icon.COG), () -> false, () -> List.of(label));
    }

    /** Opens the frequency screen of the machine (or of the held card when {@code card}). */
    public static UIElement frequency(boolean card) {
        var visuals = frequencyVisuals(card);
        return LdlibToolbarButton.sideButton(visuals.glyph(), visuals.selected(),
                backwards -> PacketDistributor.sendToServer(
                        card ? OpenFrequencyMenuPacket.forCard() : OpenFrequencyMenuPacket.forBlock()),
                visuals.tooltip());
    }

    /** The cog that opens an output configuration screen. */
    public static UIElement configure(Component label, Runnable action) {
        var visuals = configureVisuals(label);
        return LdlibToolbarButton.sideButton(visuals.glyph(), visuals.selected(),
                backwards -> action.run(), visuals.tooltip());
    }

    /** A two-state mode button: {@code off} or {@code on} glyph and the matching tooltip lines. */
    public static UIElement toggle(IGuiTexture off, IGuiTexture on, BooleanSupplier state, Runnable action,
            List<Component> offTooltip, List<Component> onTooltip) {
        return LdlibToolbarButton.sideButton(() -> state.getAsBoolean() ? on : off, () -> false,
                backwards -> action.run(), () -> state.getAsBoolean() ? onTooltip : offTooltip);
    }

    public static Icon redstoneIcon(RedstoneMode mode) {
        return switch (mode) {
            case IGNORE -> Icon.REDSTONE_IGNORE;
            case LOW_SIGNAL -> Icon.REDSTONE_LOW;
            case HIGH_SIGNAL -> Icon.REDSTONE_HIGH;
            case SIGNAL_PULSE -> Icon.REDSTONE_PULSE;
        };
    }

    public static ButtonToolTips redstoneDescription(RedstoneMode mode) {
        return switch (mode) {
            case IGNORE -> ButtonToolTips.AlwaysActive;
            case LOW_SIGNAL -> ButtonToolTips.ActiveWithoutSignal;
            case HIGH_SIGNAL -> ButtonToolTips.ActiveWithSignal;
            case SIGNAL_PULSE -> ButtonToolTips.ActiveOnPulse;
        };
    }

    public static Icon fullnessIcon(FullnessMode mode) {
        return switch (mode) {
            case EMPTY -> Icon.FULLNESS_EMPTY;
            case HALF -> Icon.FULLNESS_HALF;
            case FULL -> Icon.FULLNESS_FULL;
        };
    }

    public static ButtonToolTips fullnessDescription(FullnessMode mode) {
        return switch (mode) {
            case EMPTY -> ButtonToolTips.MoveWhenEmpty;
            case HALF -> ButtonToolTips.MoveWhenWorkIsDone;
            case FULL -> ButtonToolTips.MoveWhenFull;
        };
    }

    public static Icon transferDirectionIcon(OperationMode mode) {
        return switch (mode) {
            case FILL -> Icon.ARROW_LEFT;
            case EMPTY -> Icon.ARROW_RIGHT;
        };
    }

    public static ButtonToolTips transferDirectionDescription(OperationMode mode) {
        return switch (mode) {
            case FILL -> ButtonToolTips.TransferToStorageCell;
            case EMPTY -> ButtonToolTips.TransferToNetwork;
        };
    }

    public static Icon fuzzyIcon(FuzzyMode mode) {
        return switch (mode) {
            case PERCENT_25 -> Icon.FUZZY_PERCENT_25;
            case PERCENT_50 -> Icon.FUZZY_PERCENT_50;
            case PERCENT_75 -> Icon.FUZZY_PERCENT_75;
            case PERCENT_99 -> Icon.FUZZY_PERCENT_99;
            case IGNORE_ALL -> Icon.FUZZY_IGNORE;
        };
    }

    public static ButtonToolTips fuzzyDescription(FuzzyMode mode) {
        return switch (mode) {
            case PERCENT_25 -> ButtonToolTips.FZPercent_25;
            case PERCENT_50 -> ButtonToolTips.FZPercent_50;
            case PERCENT_75 -> ButtonToolTips.FZPercent_75;
            case PERCENT_99 -> ButtonToolTips.FZPercent_99;
            case IGNORE_ALL -> ButtonToolTips.FZIgnoreAll;
        };
    }

    /** A button cycling through any number of glyphs; {@code tooltips} holds the lines of each state. */
    public static UIElement states(List<IGuiTexture> glyphs, IntSupplier state, Runnable action,
            List<List<Component>> tooltips) {
        return LdlibToolbarButton.sideButton(
                () -> glyphs.get(Math.max(0, Math.min(state.getAsInt(), glyphs.size() - 1))), () -> false,
                backwards -> action.run(),
                () -> tooltips.get(Math.max(0, Math.min(state.getAsInt(), tooltips.size() - 1))));
    }

    /** The paging button: a left click goes to the next page and a right click to the previous one. */
    public static UIElement page(IntSupplier page, IntSupplier totalPages, Runnable previous, Runnable next,
            BooleanSupplier remappedRightClick) {
        return LdlibToolbarButton.sideButtonIf(() -> Glyphs.PAGE, () -> false, backwards -> {
            backwards |= remappedRightClick.getAsBoolean();
            int current = page.getAsInt();
            if (!backwards && current < totalPages.getAsInt() - 1) {
                next.run();
                return true;
            }
            if (backwards && current > 0) {
                previous.run();
                return true;
            }
            return false;
        }, () -> List.of(Component.translatable("ae2lt.gui.page.next_left_click"),
                Component.translatable("ae2lt.gui.page.previous_right_click")));
    }
}
