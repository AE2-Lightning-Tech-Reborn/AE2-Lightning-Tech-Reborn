package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.Icon;
import appeng.client.gui.me.common.Repo;
import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import appeng.client.gui.style.ScreenStyle;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import appeng.api.behaviors.ContainerItemStrategies;
import appeng.api.behaviors.EmptyingAction;
import appeng.api.config.Settings;
import appeng.api.config.ViewItems;
import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.GenericStack;
import appeng.core.localization.ButtonToolTips;
import appeng.core.localization.Tooltips;
import appeng.core.definitions.AEItems;
import appeng.core.network.ServerboundPacket;
import appeng.core.network.serverbound.InventoryActionPacket;
import appeng.helpers.InventoryAction;
import appeng.menu.SlotSemantics;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.parts.encoding.EncodingMode;
import appeng.api.stacks.AEItemKey;
import guideme.PageAnchor;
import com.moakiee.ae2lt.logic.tianshu.terminal.ProcessingPatternEncodingType;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuEncodingMode;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuPatternUploadRouting;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuUploadTargetData;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.config.TianshuUploadMatchMode;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.menu.Ae2ltSlotSemantics;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.registry.ModItems;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.VanillaSpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import appeng.client.gui.me.common.RepoSlot;
import org.lwjgl.glfw.GLFW;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import com.moakiee.ae2lt.logic.compat.AdvancedAECompat;
import org.anti_ad.mc.ipn.api.IPNIgnore;
import org.jetbrains.annotations.Nullable;

@IPNIgnore
public class TianshuPatternEncodingTermScreen<M extends TianshuPatternEncodingTermMenu>
        extends TianshuMaintenanceTermScreen<M> {
    private static final Icon BLANK_PATTERN_HINT = Icon.BACKGROUND_BLANK_PATTERN;
    private final Map<EncodingMode, TianshuEncodingModePanel> modePanels =
            new EnumMap<>(EncodingMode.class);
    private final Map<TianshuEncodingMode, UIElement> modeTabs =
            new EnumMap<>(TianshuEncodingMode.class);
    private final TianshuClosedLoopEncodingPanel closedLoopPanel;
    private final Map<String, EncodingControl> encodingControls = new java.util.LinkedHashMap<>();
    private final TianshuOmniversalEncodingPanel omniversalPanel;
    private final List<ProcessingMultiplierButton> processingModeButtons;
    private final CompactButton advancedEncoding;
    private final CompactButton overloadEncoding;
    private final RepoSlot networkBlankPatternSlot;
    private final Item blankPatternItem;
    @Nullable
    private GridInventoryEntry cachedNetworkBlankPatternEntry;
    private int observedEncodingAck;

    private final UIElement encodePatternButton;
    private final TianshuRecipeSelection recipeSelection = new TianshuRecipeSelection(this);

    public TianshuRecipeSelection recipeSelection() {
        return recipeSelection;
    }

    public TianshuPatternEncodingTermScreen(
            M menu,
            Inventory inventory,
            Component title,
            ScreenStyle style) {
        super(menu, inventory, title, style);

        for (var mode : EncodingMode.values()) {
            var panel = switch (mode) {
                case CRAFTING -> new TianshuCraftingEncodingPanel(this);
                case PROCESSING -> new TianshuProcessingEncodingPanel(this, widgets);
                case SMITHING_TABLE -> new TianshuSmithingTableEncodingPanel(this);
                case STONECUTTING -> new TianshuStonecuttingEncodingPanel(this);
            };
            var tabButton = TianshuEncodingControls.tab(LdlibAe2Icons.texture(panel.getIcon()),
                    () -> menu.tianshuMode == TianshuEncodingMode.fromAe2(mode),
                    panel.getTabTooltip(), () -> menu.setMode(mode));

            var modeIndex = modeTabs.size();
            addEncodingControl("modeTabButton" + modeIndex, tabButton, 22, 22);
            modeTabs.put(TianshuEncodingMode.fromAe2(mode), tabButton);
            modePanels.put(mode, panel);
        }

        encodePatternButton = addEncodingControl("encodePattern", LdlibToolbarButton.toolbar(0, 0,
                () -> LdlibAe2Icons.texture(Icon.WHITE_ARROW_DOWN), menu::encode, this::encodePatternTooltip), 16, 16);
        encodePatternButton.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                if (hasShiftDown()) {
                    var selection = TianshuUploadSourceSelection.collect(menu);
                    switchToScreen(new TianshuUploadAliasManagementScreen<>(
                            this, selection.sourceKey(), selection.initialQuery()));
                } else {
                    menu.undoLastUpload();
                }
                event.stopPropagation();
            }
        });

        addExtraTab(TianshuEncodingMode.CLOSED_LOOP, ModItems.CLOSED_LOOP_PATTERN.get().getDefaultInstance(),
                Component.translatable("ae2lt.tianshu.terminal.mode.closed_loop"), "modeTabButton4");
        closedLoopPanel = new TianshuClosedLoopEncodingPanel(this,
                () -> switchToScreen(new TianshuClosedLoopPatternConfigScreen<>(this)));
        if (com.moakiee.ae2lt.integration.useless.UselessModCompat.isLoaded()) {
            addExtraTab(TianshuEncodingMode.OMNIVERSAL,
                    com.moakiee.ae2lt.integration.useless.UselessModCompat.icon(),
                    Component.translatable("ae2lt.tianshu.terminal.mode.omniversal"), "modeTabButton5");
        }
        omniversalPanel = new TianshuOmniversalEncodingPanel(this);

        processingModeButtons = List.of(
                addProcessingMultiplierButton("processingMultiply2", 2, 4),
                addProcessingMultiplierButton("processingMultiply5", 5, 10),
                addProcessingMultiplierButton("processingDivide2", -2, -4),
                addProcessingMultiplierButton("processingDivide5", -5, -10));
        advancedEncoding = addCompactButton("advancedEncodingButton",
                Component.translatable("ae2lt.tianshu.terminal.encoding.advanced.short"),
                () -> switchToScreen(new TianshuAdvancedPatternConfigScreen<>(this)));
        overloadEncoding = addCompactButton("overloadEncodingButton",
                Component.translatable("ae2lt.tianshu.terminal.encoding.overload.short"),
                () -> switchToScreen(new TianshuOverloadPatternConfigScreen<>(this)));
        blankPatternItem = AEItems.BLANK_PATTERN.asItem();
        networkBlankPatternSlot = new NetworkBlankPatternSlot(repo);
        observedEncodingAck = menu.triggeredUploadAck;
    }

    @Override
    public void init() {
        super.init();
        var blankPatternSlots = menu.getSlots(SlotSemantics.BLANK_PATTERN);
        if (!blankPatternSlots.isEmpty()) {
            var disabledSlot = blankPatternSlots.getFirst();
            networkBlankPatternSlot.x = disabledSlot.x;
            networkBlankPatternSlot.y = disabledSlot.y;
            menu.slots.add(networkBlankPatternSlot);
        }
    }

    @Override
    protected void buildTerminalControls(UIElement root, net.minecraft.client.renderer.Rect2i bounds) {
        modePanels.forEach((mode, panel) -> panel.mount(root, bounds, "modePanel" + mode.ordinal()));
        omniversalPanel.mount(root, bounds, "omniversalPanel");
        closedLoopPanel.mount(root, bounds);
        encodingControls.forEach((id, control) -> LdlibScreens.at(root, getStyle(), bounds,
                id, control.element(), control.width(), control.height()));
        root.addChild(LdlibScreens.at(recipeSelection, 0, 0, imageWidth, imageHeight));
        mountEncodingControls(root, bounds);
    }

    protected void mountEncodingControls(UIElement root, net.minecraft.client.renderer.Rect2i bounds) {}

    protected void unmountEncodingControls() {}

    protected void updateEncodingControls() {}

    @Override
    protected void releaseTerminalControls() {
        recipeSelection.removeSelf();
        unmountEncodingControls();
        modePanels.values().forEach(TianshuEncodingModePanel::unmount);
        omniversalPanel.unmount();
        closedLoopPanel.unmount();
        encodingControls.values().forEach(control -> control.element().removeSelf());
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (terminalUi != null && key != GLFW.GLFW_KEY_ESCAPE && key != GLFW.GLFW_KEY_TAB
                && closedLoopPanel.hasFocusedNumber()) {
            terminalUi.getWidget().keyPressed(key, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private <T extends UIElement> T addEncodingControl(String id, T element, int width, int height) {
        encodingControls.put(id, new EncodingControl(element, width, height));
        return element;
    }

    private CompactButton addCompactButton(String widgetId, Component label, Runnable onPress) {
        var bounds = getStyle().getWidget(widgetId);
        return addEncodingControl(widgetId, new CompactButton(bounds.getWidth(), bounds.getHeight(), label, onPress),
                bounds.getWidth(), bounds.getHeight());
    }

    private ProcessingMultiplierButton addProcessingMultiplierButton(
            String widgetId, int factor, int shiftedFactor) {
        var button = addCompactButton(widgetId, processingMultiplierLabel(factor),
                () -> menu.multiplyProcessing(hasShiftDown() ? shiftedFactor : factor));
        return new ProcessingMultiplierButton(button, factor, shiftedFactor);
    }

    private static Component processingMultiplierLabel(int factor) {
        return Component.literal((factor < 0 ? "÷" : "×") + Math.abs(factor));
    }

    private void addExtraTab(
            TianshuEncodingMode mode, net.minecraft.world.item.ItemStack icon,
            Component tooltip, String widgetId) {
        var tab = TianshuEncodingControls.tab(TianshuEncodingControls.tabItem(icon),
                () -> menu.tianshuMode == mode, tooltip, () -> menu.setTianshuMode(mode));
        addEncodingControl(widgetId, tab, 22, 22);
        modeTabs.put(mode, tab);
    }

    @Override
    protected PageAnchor getHelpTopic() {
        String fragment = switch (menu.tianshuMode) {
            case PROCESSING -> "processing-patterns";
            case CLOSED_LOOP -> "closed-loop-patterns";
            default -> null;
        };
        return fragment == null ? super.getHelpTopic() : terminalHelpTopic(menu, fragment);
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        observeEncodingAck();
        var selected = menu.tianshuMode;
        for (var mode : EncodingMode.values()) {
            var modeSelected = selected.ae2Mode() == mode;
            modePanels.get(mode).setVisible(modeSelected);
        }
        if (menu.hasTriggeredUploadAck()
                && TianshuRecipeTransferContext.isEncodingResultReady(
                        menu, firstEncodedPattern())) {
            uploadAfterEncoding();
            if (minecraft.screen != this) return;
        }
        boolean processing = selected == TianshuEncodingMode.PROCESSING;
        boolean shifted = hasShiftDown();
        processingModeButtons.forEach(control -> {
            control.button().setVisible(processing);
            control.button().setMessage(processingMultiplierLabel(
                    shifted ? control.shiftedFactor() : control.factor()));
        });
        boolean hasDraftInput = hasProcessingDraftInput();
        updateEncodingButton(advancedEncoding, ProcessingPatternEncodingType.ADVANCED,
                processing && AdvancedAECompat.isLoaded(), hasDraftInput, "advanced");
        updateEncodingButton(overloadEncoding, ProcessingPatternEncodingType.OVERLOAD,
                processing, hasDraftInput, "overload");
        boolean closedLoop = selected == TianshuEncodingMode.CLOSED_LOOP;
        closedLoopPanel.setVisible(closedLoop);
        omniversalPanel.setVisible(selected == TianshuEncodingMode.OMNIVERSAL);
        setSlotsHidden(Ae2ltSlotSemantics.TIANSHU_GLOBAL_RESERVE_MARK, true);
        modePanels.values().forEach(panel -> {
            if (panel.isVisible()) panel.updateBeforeRender();
        });
        omniversalPanel.updateBeforeRender();
        closedLoopPanel.updateBeforeRender();
        recipeSelection.update();
        updateEncodingControls();
    }

    private void observeEncodingAck() {
        var current = firstEncodedPattern();
        if (observedEncodingAck != menu.triggeredUploadAck) {
            observedEncodingAck = menu.triggeredUploadAck;
            TianshuRecipeTransferContext.acceptEncodedPattern(menu, current);
        }
    }

    private void updateEncodingButton(CompactButton button, ProcessingPatternEncodingType type,
                                      boolean visible, boolean enabled, String key) {
        button.setVisible(visible);
        button.setActive(enabled);
        boolean armed = menu.processingEncodingType.includes(type);
        button.setMessage(Component.translatable(
                "ae2lt.tianshu.terminal.encoding." + key + ".short")
                .withStyle(armed ? ChatFormatting.GREEN : ChatFormatting.WHITE));
        button.tooltip = Component.translatable(
                "ae2lt.tianshu.terminal.encoding." + key + (armed ? ".armed" : ""));
    }

    private boolean hasProcessingDraftInput() {
        for (var slot : menu.getProcessingInputSlots()) {
            if (!slot.getItem().isEmpty()) return true;
        }
        return false;
    }

    ItemStack firstEncodedPattern() {
        return menu.getSlots(SlotSemantics.ENCODED_PATTERN).stream()
                .map(Slot::getItem).filter(item -> !item.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
    }

    private void uploadAfterEncoding() {
        var stack = firstEncodedPattern();
        if (stack.isEmpty()) return;
        // The server is authoritative for validating a closed-loop payload. Routing by the
        // item type here keeps the shared upload button responsive even when the client cannot
        // decode a registry-backed payload and lets the server report a proper upload failure.
        TianshuPatternUploadRouting.Route route;
        if (stack.getItem() instanceof ClosedLoopPatternItem) {
            route = TianshuPatternUploadRouting.Route.CLOSED_LOOP_STORAGE;
        } else if (com.moakiee.ae2lt.integration.useless.UselessModCompat.isOmniversalPattern(stack)) {
            route = TianshuPatternUploadRouting.Route.OMNIVERSAL_FURNACE;
        } else {
            route = minecraft.level != null
                    ? TianshuPatternUploadRouting.classify(stack, minecraft.level)
                    : TianshuPatternUploadRouting.Route.INVALID;
        }
        TianshuUploadTargetData target = null;
        if (route == TianshuPatternUploadRouting.Route.PROCESSING_PROVIDER
                && AE2LTClientConfig.uploadMatchMode() != TianshuUploadMatchMode.OFF) {
            if (!menu.requestUploadTargetsAfterEncoding() || !menu.hasFreshUploadTargetsAfterEncoding()) return;
            target = TianshuDirectUploadClient.findAutomaticTarget(menu);
        }
        if (!menu.consumeTriggeredUpload()) return;
        boolean directUploadRequested = menu.consumeDirectUploadRequest();
        switch (route) {
            case OMNIVERSAL_FURNACE -> menu.uploadEncodedPattern();
            case CLOSED_LOOP_STORAGE, CRAFTING_ASSEMBLER -> {
                menu.uploadEncodedPattern();
                TianshuDirectUploadClient.awaitResult(menu, null);
            }
            case PROCESSING_PROVIDER -> {
                if (target != null) {
                    menu.uploadTianshuPatternToTarget(target.group(), true);
                    TianshuDirectUploadClient.awaitResult(menu, target.group().name());
                } else {
                    switchToScreen(new TianshuUploadTargetScreen<>(this, directUploadRequested));
                }
            }
            case INVALID -> { }
        }
    }

    /** Opens the provider picker immediately after a recipe viewer restores this parent screen. */
    public boolean openDirectUploadFallback() {
        if (!menu.consumeTriggeredUpload()) return false;
        if (!menu.consumeDirectUploadRequest()) return false;
        switchToScreen(new TianshuUploadTargetScreen<>(this, true));
        return true;
    }

    private List<Component> encodePatternTooltip() {
        var lines = new java.util.ArrayList<Component>(
                menu.tianshuMode == TianshuEncodingMode.OMNIVERSAL && TianshuUploadTriggerClient.shouldTrigger()
                        ? List.of(Component.translatable("ae2lt.tianshu.omniversal.encode_upload"),
                                Component.translatable("ae2lt.tianshu.omniversal.encode_upload.tooltip"))
                        : List.of(ButtonToolTips.Encode.text().copy().append("\n")
                                .append(ButtonToolTips.EncodeDescription.text())));
        lines.add(Component.translatable("ae2lt.tianshu.upload.encode_management"));
        lines.add(Component.translatable(menu.canUndoUpload
                ? "ae2lt.tianshu.upload.encode_undo" : "ae2lt.tianshu.upload.encode_undo_empty"));
        return lines;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (recipeSelection.isExpanded()) {
            terminalUi.refreshHoveredElementAtScreen((float) mouseX, (float) mouseY);
            terminalUi.getWidget().mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (handleMaintenanceClick(button)) return true;

        if (minecraft.options.keyPickItem.matchesMouse(button)) {
            var slot = getSlotUnderMouse();
            if (isClosedLoopMemberSlot(slot) && slot.hasItem()) {
                int memberIndex = slot.getContainerSlot();
                var key = AEItemKey.of(slot.getItem());
                long copies = Math.max(1L, menu.closedLoopDraftSync.copies(memberIndex));
                switchToScreen(new TianshuSetProcessingPatternAmountScreen<>(
                        this,
                        new GenericStack(key, copies),
                        newStack -> {
                            if (newStack == null) {
                                ServerboundPacket message = new InventoryActionPacket(
                                        InventoryAction.SET_FILTER, slot.index, ItemStack.EMPTY);
                                PacketDistributor.sendToServer(message);
                            } else {
                                menu.setClosedLoopMemberCopies(memberIndex, newStack.amount());
                            }
                        }));
                return true;
            }
            if (menu.canModifyAmountForSlot(slot)) {
                var currentStack = GenericStack.fromItemStack(slot.getItem());
                if (currentStack != null) {
                    switchToScreen(new TianshuSetProcessingPatternAmountScreen<>(
                            this,
                            currentStack,
                            newStack -> {
                                ServerboundPacket message = new InventoryActionPacket(
                                        InventoryAction.SET_FILTER,
                                        slot.index,
                                        GenericStack.wrapInItemStack(newStack));
                                PacketDistributor.sendToServer(message);
                            }));
                    return true;
                }
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        if ((menu.getCarried().isEmpty() || recipeSelection.isExpanded())
                && terminalUi != null && terminalUi.getTooltipTexts() != null
                && !terminalUi.getTooltipTexts().isEmpty()) {
            var pose = graphics.pose();
            pose.pushPose();
            try {
                if (recipeSelection.isExpanded()) pose.translate(0, 0, 501);
                drawTooltip(graphics, x, y, terminalUi.getTooltipTexts());
            } finally {
                pose.popPose();
            }
            return;
        }
        var omniversalTooltip = omniversalPanel.tooltipAt(x - leftPos, y - topPos);
        if (menu.getCarried().isEmpty() && !omniversalTooltip.isEmpty()) {
            drawTooltip(graphics, x, y, omniversalTooltip);
            return;
        }
        var closedLoopTooltip = closedLoopPanel.tooltipAt(x - leftPos, y - topPos);
        if (menu.getCarried().isEmpty() && !closedLoopTooltip.isEmpty()) {
            drawTooltip(graphics, x, y, closedLoopTooltip);
            return;
        }
        if (menu.getCarried().isEmpty() && menu.canModifyAmountForSlot(hoveredSlot)) {
            var itemTooltip = new ArrayList<>(getTooltipFromContainerItem(hoveredSlot.getItem()));
            var unwrapped = GenericStack.fromItemStack(hoveredSlot.getItem());
            if (unwrapped != null) {
                itemTooltip.add(Tooltips.getAmountTooltip(ButtonToolTips.Amount, unwrapped));
            }
            itemTooltip.add(Tooltips.getSetAmountTooltip());
            drawTooltip(graphics, x, y, itemTooltip);
        } else if (menu.getCarried().isEmpty() && isClosedLoopMemberSlot(hoveredSlot)
                && hoveredSlot.hasItem()) {
            var itemTooltip = new ArrayList<>(getTooltipFromContainerItem(hoveredSlot.getItem()));
            TianshuClosedLoopEncodingPanel.appendMemberTooltip(itemTooltip, menu,
                    hoveredSlot.getContainerSlot(), hoveredSlot.getItem(), minecraft.level);
            itemTooltip.add(Tooltips.getSetAmountTooltip());
            drawTooltip(graphics, x, y, itemTooltip);
        } else {
            super.renderTooltip(graphics, x, y);
        }
    }

    private boolean isClosedLoopMemberSlot(Slot slot) {
        return slot != null
                && menu.getSlotSemantic(slot) == Ae2ltSlotSemantics.TIANSHU_CLOSED_LOOP_MEMBER;
    }

    @Override
    protected EmptyingAction getEmptyingAction(Slot slot, ItemStack carried) {
        if (menu.isProcessingPatternSlot(slot)) {
            var emptyingAction = ContainerItemStrategies.getEmptyingAction(carried);
            if (emptyingAction != null) {
                return emptyingAction;
            }
        }
        return super.getEmptyingAction(slot, carried);
    }

    /** Also used by the dedicated maintenance overview for zero-stock entries. */

    @Override
    public void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot == networkBlankPatternSlot && !slot.hasItem()) {
            LdlibAe2Icons.texture(BLANK_PATTERN_HINT).draw(graphics, 0, 0, slot.x, slot.y,
                    BLANK_PATTERN_HINT.width, BLANK_PATTERN_HINT.height, 0);
            graphics.flush();
        }
        if (isClosedLoopMemberSlot(slot) && slot.hasItem()) {
            // Render only the pattern icon here. The standard slot decoration would add the
            // display stack's amount (1) in the same corner as the per-cycle copy count below.
            graphics.renderItem(slot.getItem().copyWithCount(1), slot.x, slot.y);
            long copies = Math.max(1L,
                    menu.closedLoopDraftSync.copies(slot.getContainerSlot()));
            if (copies > 1L) {
                var poseStack = graphics.pose();
                poseStack.pushPose();
                // Keep the amount above the item at its normal slot depth.
                poseStack.translate(0, 0, 100);
                LargeStackCountRenderer.renderTerminalLabel(
                        graphics, font, slot.x, slot.y, Long.toString(copies), false);
                poseStack.popPose();
            }
        } else {
            super.renderSlot(graphics, slot);
        }

        if (shouldShowCraftableIndicatorForSlot(slot)) {
            var poseStack = graphics.pose();
            poseStack.pushPose();
            poseStack.translate(0, 0, 100);
            LargeStackCountRenderer.renderTerminalLabel(graphics, font, slot.x - 11, slot.y - 11, "+", false);
            poseStack.popPose();
        }

    }

    /**
     * AE2 only keeps meaningful network entries in its client repository. A configured rule can
     * intentionally have zero stock and no longer have a pattern, so the maintainable view adds a
     * bounded synthetic entry for that otherwise-invisible key. The entry remains client-only and
     * every interaction except opening the maintenance editor is swallowed above.
     */

    /** Filters the visible view without deleting entries from AE2's client repository. */

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = super.getTooltipFromContainerItem(stack);
        if (hoveredSlot != null && shouldShowCraftableIndicatorForSlot(hoveredSlot)) {
            lines = new ArrayList<>(lines);
            lines.add(ButtonToolTips.Craftable.text().withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    private boolean shouldShowCraftableIndicatorForSlot(Slot slot) {
        if (menu.isPatternIngredientSlot(slot)) {
            var slotContent = GenericStack.fromItemStack(slot.getItem());
            return slotContent != null && repo.isCraftable(slotContent.what());
        }
        return false;
    }

    private GridInventoryEntry findNetworkBlankPatternEntry() {
        if (cachedNetworkBlankPatternEntry != null
                && repo.getAllEntries().contains(cachedNetworkBlankPatternEntry)
                && isBlankPatternEntry(cachedNetworkBlankPatternEntry)) {
            return cachedNetworkBlankPatternEntry;
        }

        cachedNetworkBlankPatternEntry = null;
        for (var entry : repo.getAllEntries()) {
            if (isBlankPatternEntry(entry)) {
                cachedNetworkBlankPatternEntry = entry;
                return entry;
            }
        }
        return null;
    }

    private boolean isBlankPatternEntry(GridInventoryEntry entry) {
        return entry.getWhat() instanceof AEItemKey key && key.getItem() == blankPatternItem;
    }

    private final class NetworkBlankPatternSlot extends RepoSlot {
        private NetworkBlankPatternSlot(Repo repo) {
            super(repo, 0, 0, 0);
        }

        @Override
        public GridInventoryEntry getEntry() {
            return repo.isEnabled() ? findNetworkBlankPatternEntry() : null;
        }
    }

    @Override
    public void onClose() {
        if (config.isClearGridOnClose()) {
            menu.clear();
        }
        super.onClose();
    }

    private record EncodingControl(UIElement element, int width, int height) {
    }

    private record ProcessingMultiplierButton(CompactButton button, int factor, int shiftedFactor) {
    }

    /** The compact face and scaled label are children of the terminal's encoding tree. */
    private static final class CompactButton extends Button {
        private static final float TEXT_SCALE = 0.65F;
        private Component message;
        private Component tooltip;

        private CompactButton(int width, int height, Component message, Runnable onPress) {
            this.message = message;
            noText();
            layout(l -> l.width(width).height(height).paddingAll(0));
            LdlibScreens.tooltip(this, () -> tooltip == null ? List.of() : List.of(tooltip));
            setOnClick(event -> {
                event.stopPropagation();
                onPress.run();
            });
            var normal = VanillaSpriteTexture.of("ae2:button");
            var highlighted = VanillaSpriteTexture.of("ae2:button_highlighted");
            var disabled = VanillaSpriteTexture.of("ae2:button_disabled");
            var idle = IGuiTexture.dynamic(() -> !isActive() ? disabled : isFocused() ? highlighted : normal);
            var hover = IGuiTexture.dynamic(() -> isActive() ? highlighted : disabled);
            buttonStyle(style -> style.baseTexture(idle).hoverTexture(hover).pressedTexture(hover));
            var label = new UIElement().setAllowHitTest(false);
            label.layout(l -> l.widthPercent(100).heightPercent(100));
            label.style(style -> style.background((graphics, mouseX, mouseY, left, top, w, h, ticks) -> {
                var font = Minecraft.getInstance().font;
                int color = !isActive() ? 0xFF413F54 : isHover() ? 0xFF517497 : 0xFFF2F2F2;
                int yOffset = !isActive() ? -1 : isHover() ? 0 : 1;
                float textX = (w / TEXT_SCALE - font.width(this.message)) / 2.0F;
                float textY = (h / TEXT_SCALE - 9) / 2.0F + 1.0F - yOffset / TEXT_SCALE;
                var pose = graphics.pose();
                pose.pushPose();
                try {
                    pose.translate(left, top, 10);
                    pose.scale(TEXT_SCALE, TEXT_SCALE, 1);
                    LDLibFonts.drawText(graphics, font, this.message, Math.round(textX), Math.round(textY), color, false);
                } finally {
                    pose.popPose();
                }
            }));
            addChild(label);
        }

        private void setMessage(Component message) {
            this.message = message;
        }
    }
}
