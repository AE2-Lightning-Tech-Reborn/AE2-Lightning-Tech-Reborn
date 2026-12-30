package com.moakiee.ae2lt.machine.largeoverload;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import com.lowdragmc.lowdraglib2.gui.slot.ItemHandlerSlot;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibText;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.client.multiblock.MultiblockIssueHighlighter;
import com.moakiee.ae2lt.client.multiblock.MultiblockPreviewScreen;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;
import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeUi;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Native LDLib UI for the Large Overload Factory controller and hatches. */
public final class LargeFactoryUi {
    public static final int GUI_WIDTH = 176;
    private static final int ENTRY_PANEL_X = 7;
    private static final int ENTRY_PANEL_Y = 31;
    private static final int ENTRY_PANEL_W = 162;
    private static final int ENTRY_PANEL_H = 72;
    private static final int ENTRY_ROW_H = 12;
    private static final ResourceLocation CONTROLLER_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/large_overload_controller.png");
    private static final ResourceLocation HATCH_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/large_overload_hatch.png");

    private static final Map<ModularUI, Session> CLIENT_SESSIONS = new WeakHashMap<>();

    private LargeFactoryUi() {
    }

    public static InteractionResult open(Level level, BlockPos pos, Player player) {
        if (player.isSpectator()) return InteractionResult.FAIL;
        var be = level.getBlockEntity(pos);
        if (be == null) return InteractionResult.PASS;
        if (!level.isClientSide) {
            NativeUi.open(player, be);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static InteractionResult openController(Level level, BlockPos part, Player player) {
        if (player.isSpectator()) return InteractionResult.FAIL;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        var world = LargeFactoryWorld.getIfPresent(level);
        var binding = world == null ? null : world.ownership.at(part);
        if (binding == null) return InteractionResult.PASS;
        var controllerPos = binding.formation().controller();
        if (!controllerPos.equals(part) && !PlayerWorldActions.mayInteract(player, level, controllerPos)) {
            return InteractionResult.FAIL;
        }
        return open(level, controllerPos, player);
    }

    public static Session session(ModularUI ui) {
        return CLIENT_SESSIONS.get(ui);
    }

    public static ModularUI create(BlockEntity host, Player player) {
        var component = LargeFactoryRegistration.component(host.getBlockState());
        IItemHandlerModifiable items = host instanceof LargeFactoryHatchBlockEntity hatch
                ? InternalInventoryHandler.of(hatch.inventory())
                : host instanceof LargeFactoryAuxBlockEntity aux
                        ? aux.inventory()
                        : new ItemStackHandler(0);
        int machineSlots = items.getSlots();
        int height = machineSlots > 0 ? 226 : 228;
        var session = new Session(host, component, items, machineSlots);
        var title = host.getBlockState().getBlock().getName();

        var ui = new MachineUiBuilder(player, GUI_WIDTH, height)
                .style(machineSlots > 0 ? "/screens/large_factory_pattern.json" : "/screens/large_factory.json")
                .background(machineSlots > 0 ? HATCH_TEXTURE : CONTROLLER_TEXTURE, 0, 0);

        ui.textOverride("dialog_title", () -> Client.fit(title, GUI_WIDTH - 36));
        if (machineSlots > 0) {
            ui.textOverride("interface_config", () -> session.entriesView
                    ? Client.fit(text("entries"), 108)
                    : component.isPatternHatch()
                            ? Component.translatable("gui.ae2.Patterns")
                            : text(component == LargeFactoryComponent.CRYSTAL_HATCH ? "catalysts" : "process_cores"));
        }

        // Synced UI state
        var syncedPage = ui.syncInt(() -> session.page);
        var syncedEntriesView = ui.syncBoolean(() -> session.entriesView);
        var syncedSnapshot = ui.syncTag(() -> writeSnapshot(
                session.buildSnapshot(player), player.registryAccess()));

        // Slots (paged pattern or hatch slots)
        String semanticId = component.isPatternHatch() ? "ENCODED_PATTERN" : "CONFIG";
        for (int i = 0; i < machineSlots; i++) {
            int slotIndex = i;
            var slot = new PagedFactorySlot(items, slotIndex, component.isPatternHatch(), session);
            ItemSlot element = component.isPatternHatch()
                    ? ui.patternSlot(slot)
                    : new ItemSlot().bind(slot);
            if (!component.isPatternHatch()) {
                element.style(s -> s.background(IGuiTexture.EMPTY));
            }
            ui.placeAtSlot(semanticId, slotIndex % 36, element, 16, 16);
            session.slotElements.add(element);
        }
        session.syncSlotVisibility();
        ui.playerInventory();

        // Status icon widget
        var statusIcon = new UIElement().setId("factoryStatus");
        if (ui.isClient()) {
            Client.decorateStatusIcon(statusIcon, title, session);
        }
        ui.widget("factoryStatus", statusIcon, 16, 16);

        // Energy bar gauge on controller / energy hatch
        if (machineSlots == 0) {
            ui.gauge("energyBar", images -> MachineGauges.energyBar(
                    images.apply("energyBar"),
                    () -> session.snapshot.storedEnergy(),
                    () -> session.snapshot.energyCapacity(),
                    "ae2lt.gui.overload_factory.energy.tooltip"));
        }

        // Left toolbar buttons (matching exact order of LargeFactoryScreen)
        if (session.pages() > 1) {
            ui.toolbarButton(
                    () -> Client.pageIcon(session),
                    () -> false,
                    backwards -> {
                        if (!session.entriesView) {
                            session.setPage(session.page + (backwards ? -1 : 1));
                        }
                    },
                    () -> Client.pageTooltip(session),
                    () -> true).setId("page");
        }
        if (session.processingHatch()) {
            ui.toolbarButton(
                    () -> Client.modeIcon(session),
                    () -> session.snapshot.passive(),
                    backwards -> session.toggleMode(player),
                    () -> Client.modeTooltip(session),
                    () -> true).setId("mode");

            ui.toolbarButton(
                    () -> Client.entriesIcon(session),
                    () -> session.entriesView,
                    backwards -> session.toggleEntriesView(),
                    () -> Client.entriesTooltip(session),
                    () -> true).setId("entries");
        }
        ui.toolbarButton(
                () -> Client.powerIcon(session),
                () -> session.snapshot.networkEnergy(),
                backwards -> session.togglePower(player),
                () -> Client.powerTooltip(session),
                () -> true).setId("power");

        if (session.processingHatch()) {
            ui.toolbarButton(
                    () -> Client.icon(Icon.ENTER),
                    () -> false,
                    backwards -> session.recover(player),
                    () -> List.of(text("recover")),
                    () -> true).setId("recover");
        }

        if (component == LargeFactoryComponent.CONTROLLER) {
            ui.toolbarButton(
                    () -> Client.glyph("quick_build"),
                    () -> false,
                    backwards -> session.startBuild(player),
                    () -> List.of(
                            Component.translatable("ae2lt.multiblock.gui.auto_build"),
                            Component.translatable("ae2lt.multiblock.gui.auto_build_hint")
                                    .withStyle(ChatFormatting.GRAY)),
                    () -> true).setId("autoBuild");

            var previewBtn = ui.toolbarButton(
                    () -> Client.glyph("structure_preview"),
                    () -> false,
                    backwards -> { },
                    () -> Client.openPreview(ui.root(), host.getBlockPos()),
                    () -> List.of(Component.translatable("ae2lt.multiblock.gui.preview")),
                    () -> true).setId("structurePreview");
            if (!ui.isClient()) {
                ui.root().onMessage("preview_auto_build", data -> session.startBuild(player));
            }
            previewBtn.setId("structurePreview");

            ui.toolbarButton(
                    () -> Client.glyph("structure_scan"),
                    () -> false,
                    backwards -> session.scan(player),
                    () -> session.pendingScanHighlight = true,
                    () -> List.of(
                            Component.translatable("ae2lt.multiblock.gui.scan"),
                            Component.translatable("ae2lt.multiblock.gui.scan_hint")
                                    .withStyle(ChatFormatting.GRAY)),
                    () -> true).setId("structureScan");
        }

        // Scroll wheel paging (entries view or pattern pages)
        ui.onServerRootEvent(UIEvents.MOUSE_WHEEL, event -> {
            if (event.deltaY == 0) return;
            int step = event.deltaY > 0 ? -1 : 1;
            if (session.entriesView) {
                session.stepEntryPage(step);
            } else if (session.pages() > 1) {
                session.setPage(session.page + step);
            }
        });

        // Client overlay labels & entries view interactive panel
        if (ui.isClient()) {
            Client.mountOverlay(ui, session);
        }

        // Server+Client interactive entries-view widgets (only when processingHatch)
        if (session.processingHatch()) {
            var entriesPrev = new UIElement().setId("entriesPrev");
            entriesPrev.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0 && session.entriesView) {
                    session.stepEntryPage(-1);
                }
            });
            if (ui.isClient()) {
                entriesPrev.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                    if (event.button == 0 && session.entriesView) UISoundUtils.playButtonClickSound();
                });
            }
            ui.place(entriesPrev, 118, 19, 26, 12);
            session.entriesOnlyElements.add(entriesPrev);

            var entriesNext = new UIElement().setId("entriesNext");
            entriesNext.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0 && session.entriesView) {
                    session.stepEntryPage(1);
                }
            });
            if (ui.isClient()) {
                entriesNext.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                    if (event.button == 0 && session.entriesView) UISoundUtils.playButtonClickSound();
                });
            }
            ui.place(entriesNext, 144, 19, 26, 12);
            session.entriesOnlyElements.add(entriesNext);

            for (int i = 0; i < 6; i++) {
                int rowIndex = i;
                var rowEl = new UIElement().setId("entryRow_" + i);
                rowEl.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
                    if (event.button == 0 && session.entriesView) {
                        session.toggleEntryRow(player, rowIndex);
                    }
                });
                if (ui.isClient()) {
                    Client.decorateEntryRow(rowEl, rowIndex, session);
                }
                ui.place(rowEl, ENTRY_PANEL_X + 1, ENTRY_PANEL_Y + 1 + i * ENTRY_ROW_H,
                        ENTRY_PANEL_W - 2, ENTRY_ROW_H);
                session.entriesOnlyElements.add(rowEl);
            }
            session.syncSlotVisibility();
        }

        if (ui.isClient()) {
            ui.onFrame(() -> {
                int nextPage = syncedPage.get();
                boolean nextEntries = syncedEntriesView.get();
                if (nextPage != session.page || nextEntries != session.entriesView) {
                    session.page = nextPage;
                    session.entriesView = nextEntries;
                    session.syncSlotVisibility();
                }
                var parsed = readSnapshot(syncedSnapshot.get(), player.registryAccess());
                if (!parsed.equals(session.snapshot)) {
                    session.snapshot = parsed;
                    Client.handleScanHighlight(session);
                }
            });
        }

        var modular = ui.build();
        CLIENT_SESSIONS.put(modular, session);
        return modular;
    }

    /** Per-open-UI state shared by server logic and client rendering/probes. */
    public static final class Session {
        public final BlockEntity host;
        public final LargeFactoryComponent component;
        private final IItemHandlerModifiable items;
        public final int machineSlots;
        private final List<ItemSlot> slotElements = new ArrayList<>();
        private final List<UIElement> entriesOnlyElements = new ArrayList<>();
        int page;
        int entryPage;
        boolean entriesView;
        public LargeFactorySnapshot snapshot = LargeFactorySnapshot.EMPTY;
        boolean pendingScanHighlight;

        Session(BlockEntity host, LargeFactoryComponent component, IItemHandlerModifiable items, int machineSlots) {
            this.host = host;
            this.component = component;
            this.items = items;
            this.machineSlots = machineSlots;
        }

        public int page() {
            return page;
        }

        public int pages() {
            return Math.max(1, (machineSlots + 35) / 36);
        }

        public boolean entriesView() {
            return entriesView;
        }

        public boolean processingHatch() {
            return component.isPatternHatch() || component == LargeFactoryComponent.CRYSTAL_HATCH;
        }

        public void setPage(int nextPage) {
            this.page = Math.clamp(nextPage, 0, pages() - 1);
            syncSlotVisibility();
        }

        public boolean toggleEntriesView() {
            if (!processingHatch()) return false;
            this.entriesView = !this.entriesView;
            syncSlotVisibility();
            return true;
        }

        public void stepEntryPage(int delta) {
            if (host instanceof LargeFactoryHatchBlockEntity hatch) {
                int maxPage = Math.max(0, (hatch.entries().size() - 1) / 6);
                entryPage = Math.clamp(entryPage + delta, 0, maxPage);
            }
        }

        void syncSlotVisibility() {
            for (int i = 0; i < slotElements.size(); i++) {
                boolean active = !entriesView && i / 36 == page;
                var el = slotElements.get(i);
                el.setVisible(active);
                el.slotStyle(s -> s.acceptQuickMove(active));
            }
            for (var el : entriesOnlyElements) {
                el.setVisible(entriesView);
            }
        }

        private LargeFactoryControllerBlockEntity controller() {
            return host instanceof LargeFactoryControllerBlockEntity c ? c
                    : host instanceof LargeFactoryHatchBlockEntity h ? h.controller()
                    : host instanceof LargeFactoryAuxBlockEntity a ? a.controller() : null;
        }

        private boolean canConfigure(Player player, BlockPos target) {
            if (player.isSpectator()) return false;
            if (player instanceof ServerPlayer server && host.getLevel() instanceof ServerLevel serverLevel) {
                return PlayerWorldActions.mayConfigure(server, serverLevel, target);
            }
            return true;
        }

        private boolean validHost(Player player) {
            return !player.isSpectator()
                    && !host.isRemoved()
                    && host.getLevel() == player.level()
                    && player.level().isLoaded(host.getBlockPos())
                    && player.level().getBlockEntity(host.getBlockPos()) == host
                    && player.distanceToSqr(host.getBlockPos().getCenter()) <= 64.0D;
        }

        public boolean toggleMode(Player player) {
            if (!validHost(player) || !(host instanceof LargeFactoryHatchBlockEntity hatch)) return false;
            if (!canConfigure(player, host.getBlockPos())) return false;
            hatch.togglePassive();
            return true;
        }

        public boolean togglePower(Player player) {
            var controller = controller();
            if (!validHost(player) || controller == null) return false;
            if (!canConfigure(player, host.getBlockPos())) return false;
            if (!controller.getBlockPos().equals(host.getBlockPos())
                    && !canConfigure(player, controller.getBlockPos())) {
                return false;
            }
            controller.toggleNetworkEnergy();
            return true;
        }

        public boolean recover(Player player) {
            if (!validHost(player) || !(host instanceof LargeFactoryHatchBlockEntity hatch)) return false;
            if (!canConfigure(player, host.getBlockPos())) return false;
            hatch.exportRecovery(player);
            return true;
        }

        public boolean startBuild(Player player) {
            if (!validHost(player) || !(host instanceof LargeFactoryControllerBlockEntity controller)
                    || !(player instanceof ServerPlayer server)) {
                return false;
            }
            if (!canConfigure(player, host.getBlockPos())) return false;
            controller.startBuild(server);
            return true;
        }

        public boolean scan(Player player) {
            if (!validHost(player) || !(host instanceof LargeFactoryControllerBlockEntity controller)) return false;
            if (!canConfigure(player, host.getBlockPos())) return false;
            if (player instanceof ServerPlayer server) controller.diagnose(server);
            else controller.requestScan();
            return true;
        }

        public boolean toggleEntryRow(Player player, int rowOffset) {
            if (!validHost(player) || !(host instanceof LargeFactoryHatchBlockEntity hatch)) return false;
            int index = entryPage * 6 + rowOffset;
            if (index < 0 || index >= hatch.entries().size() || !canConfigure(player, host.getBlockPos())) {
                return false;
            }
            hatch.toggleEntry(index);
            return true;
        }

        LargeFactorySnapshot buildSnapshot(Player player) {
            if (host.isRemoved() || host.getLevel() == null) {
                return LargeFactorySnapshot.EMPTY;
            }
            var controller = controller();
            var hatch = host instanceof LargeFactoryHatchBlockEntity h ? h : null;
            var rows = new ArrayList<LargeFactorySnapshot.Row>();
            var entries = hatch == null ? List.<LargeFactoryHatchBlockEntity.Entry>of() : hatch.entries();
            entryPage = Math.clamp(entryPage, 0, Math.max(0, (entries.size() - 1) / 6));
            for (int i = entryPage * 6; i < Math.min(entries.size(), entryPage * 6 + 6); i++) {
                var entry = entries.get(i);
                var recipe = entry.bound();
                long energy = 0;
                if (recipe != null) {
                    try {
                        energy = LargeFactoryConfig.energy(recipe);
                    } catch (ArithmeticException overflow) {
                        energy = Long.MAX_VALUE;
                    }
                }
                rows.add(new LargeFactorySnapshot.Row(i, entry.slot, entry.pattern.getPrimaryOutput(),
                        hatch.enabled(entry), entry.status, recipe == null ? "" : recipe.id().toString(),
                        entry.operations(), energy,
                        recipe == null ? 0 : recipe.lightning().highVoltage(),
                        recipe == null ? 0 : recipe.lightning().extremeHighVoltage()));
            }
            var issues = new ArrayList<LargeFactorySnapshot.Issue>();
            if (controller != null && controller.lastScan() != null) {
                for (var issue : controller.lastScan().diagnostics().stream().limit(14).toList()) {
                    issues.add(new LargeFactorySnapshot.Issue(issue.problem().name().toLowerCase(Locale.ROOT),
                            issue.position(),
                            issue.expected() == null ? "" : issue.expected().name().toLowerCase(Locale.ROOT)));
                }
            }
            if (controller != null && issues.size() < 16) {
                int[] missing = controller.missing();
                if (missing[0] > 0) {
                    issues.add(new LargeFactorySnapshot.Issue("missing_frames", controller.getBlockPos(),
                            Integer.toString(missing[0])));
                }
                if (missing[1] > 0 && issues.size() < 16) {
                    issues.add(new LargeFactorySnapshot.Issue("missing_casings", controller.getBlockPos(),
                            Integer.toString(missing[1])));
                }
            }
            boolean formed = controller != null && controller.formed();
            var account = hatch == null ? null : hatch.account();
            String status = controller == null ? "unformed" : controller.status();
            if (formed && hatch != null) {
                status = account == null ? "identity_conflict"
                        : !hatch.getMainNode().isActive() ? "network_offline"
                        : hatch.status().equals("unformed") ? "ready" : hatch.status();
            }
            int pendingCount = account == null ? 0 : account.resources.size() + (account.energyCreditAE > 0 ? 1 : 0);
            var shownCore = controller == null ? null : controller.displayCore();
            int unlockedProcesses = formed && controller.access() != null ? controller.access().unlockedIds().size() : 0;
            snapshot = new LargeFactorySnapshot(status,
                    formed, hatch != null && hatch.passive(), controller == null || controller.allowNetworkEnergy(),
                    shownCore == null ? "" : shownCore.name().toLowerCase(Locale.ROOT),
                    controller == null ? 0 : controller.energyStored(),
                    controller == null ? 0 : controller.energyCapacity(),
                    formed && controller.budget() != null
                            ? controller.budget().remainingOperations(host.getLevel().getGameTime()) : 0,
                    formed ? LargeFactoryConfig.operations(controller.core()) : 0, pendingCount,
                    entries.size(), entryPage, unlockedProcesses, List.copyOf(rows), List.copyOf(issues));
            return snapshot;
        }

        public Component structureHint() {
            var s = snapshot;
            if (s.formed()) {
                return "firmament_core".equals(s.core())
                        ? text("firmament_mode")
                        : text("process_cores_summary", s.unlockedProcesses(), LargeFactoryProcessRegistry.processCoreCount());
            }
            if (s.issues().isEmpty()) {
                return null;
            }
            var issue = s.issues().stream().filter(i -> i.problem().startsWith("missing_"))
                    .findFirst().orElse(s.issues().getFirst());
            return text("issue." + issue.problem()).copy().append(" "
                    + (issue.problem().startsWith("missing_") ? issue.expected() : issue.position().toShortString()));
        }

        int installedProcessCores() {
            var unlocked = new HashSet<ResourceLocation>();
            for (int i = 0; i < machineSlots; i++) {
                var processId = LargeFactoryProcessRegistry.matchProcess(items.getStackInSlot(i));
                if (processId != null) unlocked.add(processId);
            }
            return unlocked.size();
        }
    }

    private static final class PagedFactorySlot extends ItemHandlerSlot {
        private final int index;
        private final boolean patternHatch;
        private final Session session;

        PagedFactorySlot(IItemHandlerModifiable handler, int index, boolean patternHatch, Session session) {
            super(handler, index);
            this.index = index;
            this.patternHatch = patternHatch;
            this.session = session;
        }

        @Override
        public boolean isActive() {
            return !session.entriesView && index / 36 == session.page;
        }

        @Override
        public boolean mayPickup(Player player) {
            return isActive() && !player.isSpectator() && super.mayPickup(player);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (!isActive()) return false;
            if (patternHatch && !PatternDetailsHelper.isEncodedPattern(stack)) return false;
            return super.mayPlace(stack);
        }
    }

    private static CompoundTag writeSnapshot(LargeFactorySnapshot s, HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        tag.putString("status", s.status());
        tag.putBoolean("formed", s.formed());
        tag.putBoolean("passive", s.passive());
        tag.putBoolean("network", s.networkEnergy());
        tag.putString("core", s.core());
        tag.putLong("energy", s.storedEnergy());
        tag.putLong("cap", s.energyCapacity());
        tag.putLong("rem", s.remainingOperations());
        tag.putLong("ops", s.operationsPerTick());
        tag.putInt("pending", s.pendingTypes());
        tag.putInt("entries", s.entryCount());
        tag.putInt("entryPage", s.entryPage());
        tag.putInt("unlocked", s.unlockedProcesses());
        var rows = new ListTag();
        for (var row : s.rows()) {
            var rt = new CompoundTag();
            rt.putInt("idx", row.index());
            rt.putInt("slot", row.slot());
            var outTag = GenericStack.writeTag(registries, row.output());
            if (outTag != null) rt.put("out", outTag);
            rt.putBoolean("on", row.enabled());
            rt.putString("st", row.status());
            rt.putString("rec", row.recipe());
            rt.putLong("op", row.operations());
            rt.putLong("en", row.energy());
            rt.putLong("hi", row.high());
            rt.putLong("ex", row.extreme());
            rows.add(rt);
        }
        tag.put("rows", rows);
        var issues = new ListTag();
        for (var issue : s.issues()) {
            var it = new CompoundTag();
            it.putString("p", issue.problem());
            it.putLong("pos", issue.position().asLong());
            it.putString("exp", issue.expected());
            issues.add(it);
        }
        tag.put("issues", issues);
        return tag;
    }

    private static LargeFactorySnapshot readSnapshot(Tag raw, HolderLookup.Provider registries) {
        if (!(raw instanceof CompoundTag tag) || !tag.contains("status")) {
            return LargeFactorySnapshot.EMPTY;
        }
        var rowList = new ArrayList<LargeFactorySnapshot.Row>();
        var rows = tag.getList("rows", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); i++) {
            var rt = rows.getCompound(i);
            var out = rt.contains("out") ? GenericStack.readTag(registries, rt.getCompound("out")) : null;
            if (out == null) continue;
            rowList.add(new LargeFactorySnapshot.Row(rt.getInt("idx"), rt.getInt("slot"), out,
                    rt.getBoolean("on"), rt.getString("st"), rt.getString("rec"),
                    rt.getLong("op"), rt.getLong("en"), rt.getLong("hi"), rt.getLong("ex")));
        }
        var issueList = new ArrayList<LargeFactorySnapshot.Issue>();
        var issues = tag.getList("issues", Tag.TAG_COMPOUND);
        for (int i = 0; i < issues.size(); i++) {
            var it = issues.getCompound(i);
            issueList.add(new LargeFactorySnapshot.Issue(it.getString("p"),
                    BlockPos.of(it.getLong("pos")), it.getString("exp")));
        }
        return new LargeFactorySnapshot(tag.getString("status"), tag.getBoolean("formed"),
                tag.getBoolean("passive"), tag.getBoolean("network"), tag.getString("core"),
                tag.getLong("energy"), tag.getLong("cap"), tag.getLong("rem"), tag.getLong("ops"),
                tag.getInt("pending"), tag.getInt("entries"), tag.getInt("entryPage"),
                tag.getInt("unlocked"), List.copyOf(rowList), List.copyOf(issueList));
    }

    static Component text(String key, Object... arguments) {
        return Component.translatable("ae2lt.large_factory." + key, arguments);
    }

    static String compact(long value) {
        if (value < 10_000) return Long.toString(value);
        if (value < 1_000_000) return String.format(Locale.ROOT, "%.1fk", value / 1_000d);
        if (value < 1_000_000_000) return String.format(Locale.ROOT, "%.1fM", value / 1_000_000d);
        return String.format(Locale.ROOT, "%.1fG", value / 1_000_000_000d);
    }

    private static final class Client {
        private static final Map<String, IGuiTexture> GLYPHS = new java.util.HashMap<>();

        private static IGuiTexture icon(Icon icon) {
            return LdlibAe2Icons.texture(icon);
        }

        private static IGuiTexture glyph(String name) {
            return GLYPHS.computeIfAbsent(name, LdlibToolbarButton::glyph);
        }

        private static IGuiTexture pageIcon(Session session) {
            return LdlibAe2Icons.texture(Icon.ARROW_RIGHT, !session.entriesView);
        }

        private static List<Component> pageTooltip(Session session) {
            return List.of(Component.translatable("ae2lt.gui.page.title", session.page + 1, session.pages()),
                    Component.translatable("ae2lt.gui.page.hint").withStyle(ChatFormatting.GRAY));
        }

        private static IGuiTexture modeIcon(Session session) {
            return LdlibAe2Icons.texture(session.snapshot.passive()
                    ? Icon.VIEW_MODE_STORED : Icon.VIEW_MODE_CRAFTING);
        }

        private static List<Component> modeTooltip(Session session) {
            return session.snapshot.passive()
                    ? List.of(text("passive"), text("passive_hint"))
                    : List.of(text("active"), text("active_hint"));
        }

        private static IGuiTexture entriesIcon(Session session) {
            return LdlibAe2Icons.texture(session.entriesView ? Icon.BACK : Icon.VIEW_MODE_ALL);
        }

        private static List<Component> entriesTooltip(Session session) {
            return session.entriesView ? List.of(Component.translatable("gui.back")) : List.of(text("entries"));
        }

        private static IGuiTexture powerIcon(Session session) {
            boolean active = session.component == LargeFactoryComponent.CONTROLLER || session.snapshot.formed();
            return LdlibAe2Icons.texture(session.snapshot.networkEnergy()
                    ? Icon.POWER_UNIT_AE : Icon.POWER_UNIT_RF, active);
        }

        private static List<Component> powerTooltip(Session session) {
            return List.of(text(session.snapshot.networkEnergy() ? "network_energy" : "external_only"));
        }

        private static void openPreview(UIElement root, BlockPos pos) {
            var mc = Minecraft.getInstance();
            if (mc.level == null) return;
            var state = mc.level.getBlockState(pos);
            if (!(state.getBlock() instanceof LargeFactoryControllerBlock)) return;
            var facing = state.getValue(LargeFactoryControllerBlock.FACING);
            var center = LargeFactoryStructure.worldPosition(pos, LargeFactoryStructure.CORE, facing);
            boolean firmament = mc.level.getBlockState(center).is(ModBlocks.FIRMAMENT_CONVERSION_CORE.get());
            mc.setScreen(new MultiblockPreviewScreen(
                    mc.screen,
                    MultiblockStructureRecipes.largeFactory(firmament),
                    pos,
                    facing,
                    () -> root.sendMessage("preview_auto_build", new CompoundTag())));
        }

        private static void handleScanHighlight(Session session) {
            var snapshot = session.snapshot;
            if (snapshot.formed()) {
                MultiblockIssueHighlighter.clear();
                session.pendingScanHighlight = false;
                return;
            }
            if (!session.pendingScanHighlight) {
                return;
            }
            session.pendingScanHighlight = false;
            var mc = Minecraft.getInstance();
            if (mc.level == null || snapshot.issues().isEmpty()) {
                MultiblockIssueHighlighter.clear();
                return;
            }
            var boxes = new ArrayList<MultiblockIssueHighlighter.IssueBox>();
            for (var issue : snapshot.issues()) {
                if (issue.problem().startsWith("missing_frames") || issue.problem().startsWith("missing_casings")) {
                    continue;
                }
                var pos = issue.position().immutable();
                boolean missing = "wrong_block".equals(issue.problem())
                        && mc.level.isLoaded(pos)
                        && mc.level.getBlockState(pos).isAir();
                boxes.add(new MultiblockIssueHighlighter.IssueBox(pos, missing));
            }
            MultiblockIssueHighlighter.highlight(boxes);
        }

        private static void decorateStatusIcon(UIElement element, Component title, Session session) {
            element.style(s -> s.background((gui, mx, my, x, y, w, h, ticks) ->
                    LdlibAe2Icons.texture(session.snapshot.formed() ? Icon.HELP : Icon.INVALID)
                            .draw(gui, mx, my, (int) x, (int) y, 16, 16, ticks)));
            LdlibScreens.tooltip(element, () -> statusLines(title, session));
        }

        private static List<Component> statusLines(Component title, Session session) {
            var s = session.snapshot;
            var lines = new ArrayList<Component>();
            lines.add(title);
            lines.add(LightningStatusLines.title());
            lines.add(Component.translatable("ae2lt.gui.status.label", text("status." + s.status())));
            if (session.processingHatch()) lines.add(text("entry_summary", s.entryCount(), s.pendingTypes()));
            lines.add(text("core." + s.core()));
            if (session.processingHatch()) lines.add(text(s.passive() ? "passive" : "active"));
            lines.add(text(s.networkEnergy() ? "network_energy" : "external_only"));
            lines.add(LightningStatusLines.energy(s.storedEnergy(), s.energyCapacity()));
            String operations = s.operationsPerTick() == LargeFactoryOperationBudget.UNLIMITED
                    ? text("unlimited").getString()
                    : compact(s.remainingOperations()) + " / " + compact(s.operationsPerTick());
            lines.add(text("operations").copy().append(": " + operations));
            for (var issue : s.issues()) {
                lines.add(text("issue." + issue.problem()).copy().append(" "
                        + (issue.problem().startsWith("missing_") ? issue.expected() : issue.position().toShortString())));
            }
            return lines;
        }

        private static void mountOverlay(MachineUiBuilder ui, Session session) {
            var overlay = new UIElement().setAllowHitTest(false).style(s -> s.background(
                    (gui, mx, my, x, y, w, h, ticks) -> drawOverlay(gui, (int) x, (int) y, session)));
            ui.place(overlay, 0, 0, GUI_WIDTH, session.machineSlots > 0 ? 124 : 124);
        }

        private static void drawOverlay(GuiGraphics graphics, int left, int top, Session session) {
            var font = Minecraft.getInstance().font;
            int color = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
            var s = session.snapshot;
            if (session.entriesView) {
                GuiSprite.COMMON_WELL.draw(graphics, left + ENTRY_PANEL_X, top + ENTRY_PANEL_Y,
                        ENTRY_PANEL_W, ENTRY_PANEL_H);
                int totalPages = Math.max(1, (s.entryCount() + 5) / 6);
                String label = "< " + (s.entryPage() + 1) + "/" + totalPages + " >";
                LdlibText.drawString(graphics, font, label, left + 168 - font.width(label), top + 21, color, false);
            } else if (session.pages() > 1) {
                String pageLabel = (session.page + 1) + " / " + session.pages();
                LdlibText.drawString(graphics, font, pageLabel,
                        left + 168 - font.width(pageLabel), top + 21, color, false);
            }
            if (session.machineSlots > 0) {
                Icon.S_MACHINE.getBlitter().dest(left + 10, top + 108).blit(graphics);
                Component summary = session.component == LargeFactoryComponent.PROCESS_CORE_HATCH
                        ? Component.literal(session.installedProcessCores() + " / "
                                + LargeFactoryProcessRegistry.processCoreCount())
                        : fit(text("entry_summary_compact", s.entryCount(), s.pendingTypes()), 82);
                int summaryW = font.width(summary);
                int statusMaxW = Math.max(40, 165 - 24 - summaryW - 6);
                LdlibText.drawString(graphics, font, fit(text("status." + s.status()), statusMaxW),
                        left + 24, top + 110, color, false);
                LdlibText.drawString(graphics, font, summary, left + 165 - summaryW, top + 110, color, false);
            } else {
                Icon.S_MACHINE.getBlitter().dest(left + 12, top + 24).blit(graphics);
                LdlibText.drawString(graphics, font, fit(text("status." + s.status()), 116),
                        left + 28, top + 26, color, false);
                Icon.S_PROCESSOR.getBlitter().dest(left + 12, top + 40).blit(graphics);
                LdlibText.drawString(graphics, font, fit(text("core." + s.core()), 116),
                        left + 28, top + 42, color, false);
                Icon.SCHEDULING_DEFAULT.getBlitter().dest(left + 10, top + 54).blit(graphics);
                String limit = s.operationsPerTick() == LargeFactoryOperationBudget.UNLIMITED
                        ? text("unlimited").getString() : compact(s.operationsPerTick());
                int limitW = font.width(limit);
                LdlibText.drawString(graphics, font,
                        fit(text("operations"), Math.max(40, 144 - 28 - limitW - 6)),
                        left + 28, top + 58, color, false);
                LdlibText.drawString(graphics, font, limit, left + 144 - limitW, top + 58, color, false);
                Icon.POWER_UNIT_RF.getBlitter().dest(left + 10, top + 70).blit(graphics);
                LdlibText.drawString(graphics, font,
                        fit(Component.literal(compact(s.storedEnergy()) + " / " + compact(s.energyCapacity())), 116),
                        left + 28, top + 74, color, false);
                (s.networkEnergy() ? Icon.POWER_UNIT_AE : Icon.POWER_UNIT_RF).getBlitter()
                        .dest(left + 10, top + 86).blit(graphics);
                LdlibText.drawString(graphics, font,
                        fit(text(s.networkEnergy() ? "network_energy" : "external_only"), 116),
                        left + 28, top + 90, color, false);
                var hint = session.structureHint();
                if (hint != null) {
                    Icon.OVERLAY_ON.getBlitter().dest(left + 10, top + 102).blit(graphics);
                    LdlibText.drawString(graphics, font, fit(hint, 116), left + 28, top + 106, color, false);
                }
            }
        }

        private static void decorateEntryRow(UIElement rowEl, int rowIndex, Session session) {
            rowEl.style(s -> s.background((gui, mx, my, x, y, w, h, ticks) -> {
                var rows = session.snapshot.rows();
                if (rowIndex >= rows.size()) return;
                var row = rows.get(rowIndex);
                boolean hovered = rowEl.isHover();
                int left = (int) x;
                int top = (int) y;
                GuiSprite bgSprite;
                if (!row.enabled()) {
                    bgSprite = hovered ? GuiSprite.COMMON_ROW_DISABLED_HOVER : GuiSprite.COMMON_ROW_DISABLED;
                } else if (hovered) {
                    bgSprite = GuiSprite.TIANSHU_ROW_HOVER;
                } else {
                    bgSprite = rowIndex % 2 == 0 ? GuiSprite.TIANSHU_ROW_EVEN : GuiSprite.TIANSHU_ROW_ODD;
                }
                bgSprite.overlay(gui, left, top, ENTRY_PANEL_W - 2, ENTRY_ROW_H);
                GuiSprite dotSprite = row.enabled()
                        ? (row.status().equals("bound") ? GuiSprite.COMMON_ACCENT_GREEN : GuiSprite.COMMON_ACCENT_AMBER)
                        : GuiSprite.COMMON_ACCENT_RED;
                dotSprite.draw(gui, left + 3, top + 3, 4, 6);

                var font = Minecraft.getInstance().font;
                int color = AE2GuiPalette.color(row.enabled()
                        ? PaletteColor.DEFAULT_TEXT_COLOR : PaletteColor.MUTED_TEXT_COLOR);
                Component statusText = fit(text("status." + row.status()), 54);
                int statusW = font.width(statusText);
                Component nameText = fit(row.output().what().getDisplayName(), Math.max(36, 146 - statusW - 4));
                LdlibText.drawString(gui, font, nameText, left + 10, top + 2, color, false);
                LdlibText.drawString(gui, font, statusText, left + ENTRY_PANEL_W - 5 - statusW, top + 2, color, false);
            }));
            rowEl.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0 && session.entriesView && rowIndex < session.snapshot.rows().size()) {
                    UISoundUtils.playButtonClickSound();
                }
            });
            LdlibScreens.tooltip(rowEl, () -> {
                var rows = session.snapshot.rows();
                if (!session.entriesView || rowIndex >= rows.size()) return List.of();
                return entryTooltip(rows.get(rowIndex));
            });
        }

        private static List<Component> entryTooltip(LargeFactorySnapshot.Row row) {
            var lines = new ArrayList<Component>();
            lines.add(row.output().what().getDisplayName().copy().append(" ×" + compact(row.output().amount())));
            lines.add(Component.translatable("ae2lt.gui.status.label", text("status." + row.status()))
                    .withStyle(row.enabled() ? ChatFormatting.GRAY : ChatFormatting.RED));
            if (!row.recipe().isEmpty()) {
                lines.add(Component.literal(row.recipe()).withStyle(ChatFormatting.DARK_GRAY));
                lines.add(text("source_operations", row.operations()).copy().withStyle(ChatFormatting.GRAY));
                lines.add(text("source_cost", compact(row.energy()), row.high(), row.extreme()).copy()
                        .withStyle(ChatFormatting.AQUA));
                if (row.extreme() > 0) {
                    lines.add(text("compensation").copy().withStyle(ChatFormatting.DARK_AQUA));
                }
            }
            lines.add(text(row.enabled() ? "click_disable" : "click_enable").copy().withStyle(ChatFormatting.YELLOW));
            return lines;
        }

        private static Component fit(Component value, int width) {
            var font = Minecraft.getInstance().font;
            String text = value.getString();
            return font.width(text) <= width
                    ? value
                    : Component.literal(font.plainSubstrByWidth(text, width - font.width("…")) + "…");
        }
    }
}
