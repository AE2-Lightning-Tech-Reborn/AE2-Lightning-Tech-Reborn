package com.moakiee.ae2lt.machine.largeoverload;

import java.util.ArrayList;
import java.util.List;
import appeng.api.inventories.InternalInventory;
import appeng.api.inventories.PlatformInventoryWrapper;
import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantics;
import appeng.menu.slot.AppEngSlot;
import appeng.menu.slot.RestrictedInputSlot;
import appeng.util.inv.AppEngInternalInventory;
import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import com.moakiee.ae2lt.network.LargeFactoryStatusPacket;
import com.moakiee.ae2lt.util.LegacyTransferBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;

/** Vanilla menu actions validate host identity, range and page on the server. */
public final class LargeFactoryMenu extends AEBaseMenu {
    public static final MenuType<LargeFactoryMenu> TYPE = IMenuTypeExtension.create(LargeFactoryMenu::clientCreate);
    public static final int MODE = 0, POWER = 1, PREVIEW = 2, SCAN = 3, PAGE_PREVIOUS = 4, PAGE_NEXT = 5,
            ENTRIES_PREVIOUS = 6, ENTRIES_NEXT = 7, RECOVER = 8, BUILD = 9, ENTRIES_VIEW = 10, TOGGLE_ENTRY = 1000;
    private final BlockEntity host;
    private final BlockPos position;
    private final Inventory playerInventory;
    public final LargeFactoryComponent component;
    private final int machineSlots;
    private int page;
    private int entryPage;
    private boolean entriesView;
    private long nextSync;
    private LargeFactorySnapshot sent;
    public LargeFactorySnapshot snapshot = LargeFactorySnapshot.EMPTY;

    private LargeFactoryMenu(int id, Inventory inventory, BlockPos position, BlockEntity host,
            LargeFactoryComponent component, ResourceHandler<ItemResource> items) {
        super(TYPE, id, inventory, host);
        this.host = host; this.position = position; this.playerInventory = inventory; this.component = component;
        machineSlots = items.size();
        var wrapped = new PlatformInventoryWrapper(items);
        for (int slot = 0; slot < machineSlots; slot++) addSlot(component.isPatternHatch()
                        ? new PagedPatternSlot(wrapped, slot) : new HatchSlot(wrapped, slot),
                component.isPatternHatch() ? SlotSemantics.ENCODED_PATTERN : SlotSemantics.CONFIG);
        createPlayerInventorySlots(inventory);
    }
    private static LargeFactoryMenu clientCreate(int id, Inventory inventory, FriendlyByteBuf buf) {
        var pos = buf.readBlockPos();
        var component = buf.readEnum(LargeFactoryComponent.class);
        int count = buf.readVarInt();
        if (count < 0 || count > 144 || component.isPatternHatch() && count != component.patternSlots()) throw new IllegalArgumentException("Invalid factory inventory size");
        return new LargeFactoryMenu(id, inventory, pos, null, component, new AppEngInternalInventory(count).toResourceHandler());
    }
    public static InteractionResult open(Level level, BlockPos pos, Player player) {
        if (player.isSpectator()) return InteractionResult.FAIL;
        var be = level.getBlockEntity(pos);
        if (be == null) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server) {
            var component = LargeFactoryRegistration.component(be.getBlockState());
            var inventory = be instanceof LargeFactoryHatchBlockEntity hatch ? hatch.inventory().toResourceHandler()
                    : be instanceof LargeFactoryAuxBlockEntity aux ? LegacyTransferBridge.items(aux.inventory())
                    : InternalInventory.empty().toResourceHandler();
            server.openMenu(new SimpleMenuProvider((id, inv, ignored) -> new LargeFactoryMenu(id, inv, pos, be, component, inventory),
                    be.getBlockState().getBlock().getName()), buf -> { buf.writeBlockPos(pos); buf.writeEnum(component); buf.writeVarInt(inventory.size()); });
        }
        return (level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER);
    }
    public static InteractionResult openController(Level level, BlockPos part, Player player) {
        if (player.isSpectator()) return InteractionResult.FAIL;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        var world = LargeFactoryWorld.getIfPresent(level);
        var binding = world == null ? null : world.ownership.at(part);
        if (binding == null) return InteractionResult.PASS;
        var controllerPos = binding.formation().controller();
        if (!controllerPos.equals(part) && !PlayerWorldActions.mayInteract(player, level, controllerPos)) {
            return InteractionResult.FAIL;
        }
        return open(level, controllerPos, player);
    }
    @Override public boolean stillValid(Player player) {
        return !player.isSpectator()
                && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(position)) <= 64
                && (host == null || !host.isRemoved() && host.getLevel() == player.level()
                && player.level().isLoaded(position) && player.level().getBlockEntity(position) == host);
    }
    public int page() { return page; }
    public BlockPos position() { return position; }
    public int pages() { return Math.max(1, (machineSlots + 35) / 36); }
    public int machineSlots() { return machineSlots; }
    public void setPage(int page) { this.page = Math.clamp(page, 0, pages() - 1); }
    public boolean entriesView() { return entriesView; }
    public void setEntriesView(boolean entriesView) { this.entriesView = entriesView; }
    private LargeFactoryControllerBlockEntity controller() {
        return host instanceof LargeFactoryControllerBlockEntity c ? c : host instanceof LargeFactoryHatchBlockEntity h ? h.controller()
                : host instanceof LargeFactoryAuxBlockEntity a ? a.controller() : null;
    }
    private boolean canConfigure(Player player, BlockPos target) {
        if (player.isSpectator()) return false;
        if (player instanceof ServerPlayer server && host != null && host.getLevel() instanceof ServerLevel serverLevel) {
            return PlayerWorldActions.mayConfigure(server, serverLevel, target);
        }
        return true;
    }
    @Override public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player)) return false;
        var controller = controller();
        if (id == PAGE_PREVIOUS || id == PAGE_NEXT) { setPage(page + (id == PAGE_NEXT ? 1 : -1)); return true; }
        if (id == ENTRIES_VIEW) {
            if (!component.isPatternHatch() && component != LargeFactoryComponent.CRYSTAL_HATCH) return false;
            entriesView = !entriesView;
            return true;
        }
        if (host == null) return false;
        if (id == MODE && host instanceof LargeFactoryHatchBlockEntity hatch) {
            if (!canConfigure(player, position)) return false;
            hatch.togglePassive();
        } else if (id == BUILD && host instanceof LargeFactoryControllerBlockEntity controllerHost && player instanceof ServerPlayer server) {
            if (!canConfigure(player, position)) return false;
            controllerHost.startBuild(server);
        } else if (id == POWER && controller != null) {
            if (!canConfigure(player, position)) return false;
            if (!controller.getBlockPos().equals(position) && !canConfigure(player, controller.getBlockPos())) return false;
            controller.toggleNetworkEnergy();
        } else if (id == SCAN && host instanceof LargeFactoryControllerBlockEntity controllerHost) {
            if (!canConfigure(player, position)) return false;
            if (player instanceof ServerPlayer server) controllerHost.diagnose(server);
            else controllerHost.requestScan();
        } else if ((id == ENTRIES_PREVIOUS || id == ENTRIES_NEXT) && host instanceof LargeFactoryHatchBlockEntity hatch) {
            int maxPage = Math.max(0, (hatch.entries().size() - 1) / 6);
            entryPage = Math.clamp(entryPage + (id == ENTRIES_NEXT ? 1 : -1), 0, maxPage);
        } else if (id >= TOGGLE_ENTRY && host instanceof LargeFactoryHatchBlockEntity hatch) {
            int index = id - TOGGLE_ENTRY;
            if (index / 6 != entryPage || index >= hatch.entries().size() || !canConfigure(player, position)) return false;
            hatch.toggleEntry(index);
        } else if (id == RECOVER && host instanceof LargeFactoryHatchBlockEntity hatch) {
            if (!canConfigure(player, position)) return false;
            hatch.exportRecovery(player);
        } else return false;
        nextSync = 0; sent = null;
        broadcastChanges();
        return true;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size() || !slots.get(index).isActive()) return ItemStack.EMPTY;
        return super.quickMoveStack(player, index);
    }
    @Override protected boolean isValidQuickMoveDestination(Slot slot, ItemStack stack, boolean fromPlayer) {
        return slot.isActive() && super.isValidQuickMoveDestination(slot, stack, fromPlayer);
    }
    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(playerInventory.player instanceof ServerPlayer player) || host == null
                || host.isRemoved() || host.getLevel() == null
                || player.level().getServer().getTickCount() < nextSync) return;
        var controller = controller();
        var hatch = host instanceof LargeFactoryHatchBlockEntity h ? h : null;
        var rows = new ArrayList<LargeFactorySnapshot.Row>();
        var entries = hatch == null ? List.<LargeFactoryHatchBlockEntity.Entry>of() : hatch.entries();
        entryPage = Math.clamp(entryPage, 0, Math.max(0, (entries.size() - 1) / 6));
        for (int i = entryPage * 6; i < Math.min(entries.size(), entryPage * 6 + 6); i++) {
            var entry = entries.get(i); var recipe = entry.bound();
            long energy = 0;
            if (recipe != null) try { energy = LargeFactoryConfig.energy(recipe); } catch (ArithmeticException overflow) { energy = Long.MAX_VALUE; }
            rows.add(new LargeFactorySnapshot.Row(i, entry.slot, entry.pattern.getPrimaryOutput(), hatch.enabled(entry), entry.status,
                    recipe == null ? "" : recipe.id().toString(), entry.operations(), energy,
                    recipe == null ? 0 : recipe.lightning().highVoltage(), recipe == null ? 0 : recipe.lightning().extremeHighVoltage()));
        }
        var issues = new ArrayList<LargeFactorySnapshot.Issue>();
        if (controller != null && controller.lastScan() != null) for (var issue : controller.lastScan().diagnostics().stream().limit(14).toList()) {
            issues.add(new LargeFactorySnapshot.Issue(issue.problem().name().toLowerCase(java.util.Locale.ROOT), issue.position(),
                    issue.expected() == null ? "" : issue.expected().name().toLowerCase(java.util.Locale.ROOT)));
        }
        if (controller != null && issues.size() < 16) {
            int[] missing = controller.missing();
            if (missing[0] > 0) issues.add(new LargeFactorySnapshot.Issue("missing_frames", controller.getBlockPos(), Integer.toString(missing[0])));
            if (missing[1] > 0 && issues.size() < 16) issues.add(new LargeFactorySnapshot.Issue("missing_casings", controller.getBlockPos(), Integer.toString(missing[1])));
        }
        boolean formed = controller != null && controller.formed();
        var account = hatch == null ? null : hatch.account();
        String status = controller == null ? "unformed" : controller.status();
        if (formed && hatch != null) status = account == null ? "identity_conflict"
                : !hatch.getMainNode().isActive() ? "network_offline"
                : hatch.status().equals("unformed") ? "ready" : hatch.status();
        int pendingCount = account == null ? 0 : account.resources.size() + (account.energyCreditAE > 0 ? 1 : 0);
        var shownCore = controller == null ? null : controller.displayCore();
        int unlockedProcesses = formed && controller.access() != null ? controller.access().unlockedIds().size() : 0;
        snapshot = new LargeFactorySnapshot(status,
                formed, hatch != null && hatch.passive(), controller == null || controller.allowNetworkEnergy(),
                shownCore == null ? "" : shownCore.name().toLowerCase(java.util.Locale.ROOT),
                controller == null ? 0 : controller.energyStored(), controller == null ? 0 : controller.energyCapacity(),
                formed && controller.budget() != null ? controller.budget().remainingOperations(host.getLevel().getGameTime()) : 0,
                formed ? LargeFactoryConfig.operations(controller.core()) : 0, pendingCount,
                entries.size(), entryPage, unlockedProcesses, List.copyOf(rows), List.copyOf(issues));
        if (!snapshot.equals(sent)) PacketDistributor.sendToPlayer(player, new LargeFactoryStatusPacket(containerId, snapshot));
        sent = snapshot; nextSync = player.level().getServer().getTickCount() + 4;
    }
    private final class PagedPatternSlot extends RestrictedInputSlot {
        private final int index;
        PagedPatternSlot(InternalInventory items, int index) {
            super(PlacableItemType.PROVIDER_PATTERN, items, index);
            this.index = index;
        }
        @Override public boolean isActive() { return super.isActive() && !entriesView && index / 36 == page; }
        @Override public boolean mayPickup(Player player) { return isActive() && !player.isSpectator() && super.mayPickup(player); }
        @Override public boolean mayPlace(ItemStack stack) { return isActive() && super.mayPlace(stack); }
    }
    private final class HatchSlot extends AppEngSlot {
        HatchSlot(InternalInventory items, int index) {
            super(items, index);
        }
        @Override public boolean isActive() { return super.isActive() && !entriesView; }
        @Override public boolean mayPickup(Player player) { return isActive() && !player.isSpectator() && super.mayPickup(player); }
        @Override public boolean mayPlace(ItemStack stack) { return isActive() && super.mayPlace(stack); }
    }
}
