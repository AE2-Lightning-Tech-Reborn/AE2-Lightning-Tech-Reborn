package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.logic.world.PlayerWorldActions;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.tiangong.PhasePackets.Request;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;

@EventBusSubscriber(modid = "ae2lt")
public final class PhaseSession {
    private static final Map<UUID, PhaseSession> OPEN = new HashMap<>();
    final ServerPlayer player;
    final OverloadDeviceWorkbenchBlockEntity station;
    final boolean wheel;
    final EnumSet<Gear> selected = EnumSet.noneOf(Gear.class);
    final List<Predicate<Request>> actions = new ArrayList<>();
    Gear gear;
    UUID owner;
    UUID token;
    long revision;
    PhaseActions context;
    PhaseExchange preview;
    final java.util.Set<String> orderPresets = new java.util.LinkedHashSet<>();
    boolean orderCustom;
    final java.util.Set<net.minecraft.world.item.Item> excluded = new java.util.HashSet<>();
    final java.util.Set<net.minecraft.world.item.Item> includedGear = new java.util.HashSet<>();
    String export = "";
    String confirm = "";
    /** The action waiting for confirmation and the request that asked for it. */
    private Predicate<Request> pendingAction;
    private Request pendingRequest;
    Component prompt = Component.empty();
    String expandedGemType = "";
    boolean filterCompatibleGems;
    ItemStack managedModule = ItemStack.EMPTY;
    private ItemStack device = ItemStack.EMPTY;
    private ItemStack deviceSnapshot = ItemStack.EMPTY;
    private final PhaseStorage.Bank forge;
    private boolean manager;
    Component status = Component.empty();
    boolean failed;

    PhaseSession(ServerPlayer player, OverloadDeviceWorkbenchBlockEntity station, boolean wheel) {
        this(player, station, wheel, null);
    }

    private PhaseSession(ServerPlayer player, OverloadDeviceWorkbenchBlockEntity station, boolean wheel, PhaseStorage.Bank forge) {
        this.forge = forge;
        this.player = player;
        this.station = station;
        this.wheel = wheel;
        var equipment = station == null ? Gear.equipped(player) : Map.<Gear, ItemStack>of();
        gear = Gear.of(station == null ? player.getMainHandItem() : station.getInstalledDevice());
        if (gear == null && station == null) gear = Gear.of(player.getOffhandItem());
        if (gear == null) gear = equipment.keySet().stream().findFirst().orElse(Gear.TOOL);
        owner = player.getUUID();
        if (forge != null) return;
        var store = PhaseStorage.get(player);
        if (station != null) {
            owner = store.station(station);
        } else {
            var stack = equipment.getOrDefault(gear, ItemStack.EMPTY);
            var link = stack.get(ModDataComponents.PHASE_OWNER);
            if (link != null && store.access(player, link, true) != null) owner = link;
        }
        selected.add(gear);
    }

    public static void open(ServerPlayer player, OverloadDeviceWorkbenchBlockEntity station, boolean wheel) {
        if (station != null && !station.isPhaseWorkbench()) return;
        var previous = OPEN.remove(player.getUUID());
        if (previous != null) PhaseOrders.cancelSession(previous);
        var session = new PhaseSession(player, station, wheel);
        if (!session.validStation() || player.isSpectator()) return;
        OPEN.put(player.getUUID(), session);
        session.send();
    }

    public static void openForge(ServerPlayer player, OverloadDeviceWorkbenchBlockEntity station) {
        if (player.isSpectator()) return;
        var device = station.getInstalledDevice();
        if (device.has(ModDataComponents.PHASE_OWNER)) return;
        var module = ModuleInventory.mythic(device) ? device : ModuleInventory.installed(device).stream()
                .filter(ModuleInventory::mythic).findFirst().orElse(ItemStack.EMPTY);
        if (module.isEmpty()) return;
        var bank = new PhaseStorage.Bank("", 0);
        bank.originals.add(module.copy());
        var session = new PhaseSession(player, station, false, bank);
        if (!session.validStation()) return;
        var previous = OPEN.put(player.getUUID(), session);
        if (previous != null) PhaseOrders.cancelSession(previous);
        session.send();
    }

    boolean localForge() {
        return forge != null;
    }

    static boolean isOpen(PhaseSession session) {
        return session != null && OPEN.get(session.player.getUUID()) == session;
    }

    private void snapshot() {
        var bank = context.bank;
        if (station != null) {
            device = station.getInstalledDevice();
            deviceSnapshot = device.copy();
            var target = Gear.of(device);
            gear = target == null ? Gear.TOOL : target;
            context.stationDevice(target, device);
            manager = manages();
            if (!bank.originals.contains(managedModule)) managedModule = ItemStack.EMPTY;
        }
        revision = bank.revision;
    }

    static void registerForTest(PhaseSession session) {
        session.snapshot();
        OPEN.put(session.player.getUUID(), session);
    }

    static void close(PhaseSession session) {
        if (session == null) return;
        if (OPEN.get(session.player.getUUID()) == session) OPEN.remove(session.player.getUUID());
        PhaseOrders.cancelSession(session);
    }

    List<PhaseProfile.Preset> selectedOrderPresets() {
        var list = new ArrayList<PhaseProfile.Preset>();
        if (orderCustom && !context.profile.custom.isEmpty()) {
            list.add(new PhaseProfile.Preset("__custom__", gear, context.profile.custom));
        }
        for (var preset : context.profile.presets) {
            if (orderPresets.contains(preset.name()))
                list.add(new PhaseProfile.Preset(preset.name(), preset.icon(), context.targets(preset), true));
        }
        return list;
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("ae2lt.phase." + key, args);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var session = OPEN.remove(player.getUUID());
            if (session != null) PhaseOrders.cancelSession(session);
        }
    }

    static void refreshOrders(ServerPlayer player) {
        var session = OPEN.get(player.getUUID());
        if (session != null && !session.wheel && (!session.orderPresets.isEmpty() || session.orderCustom) && session.valid()) {
            session.send();
        }
    }

    private boolean validStation() {
        if (station == null) return true;
        var pos = station.getBlockPos();
        return (localForge() || station.isPhaseWorkbench()) && station.getLevel() == player.level() && !station.isRemoved()
                && player.canInteractWithBlock(pos, 0) && player.level().getBlockEntity(pos) == station
                && PlayerWorldActions.mayConfigure(player, player.serverLevel(), pos);
    }

    /** The bank this session may open: a workstation gives its own, a hub follows the gear. */
    PhaseStorage.Bank bank() {
        if (forge != null) return forge;
        var store = PhaseStorage.get(player);
        if (station == null) return store.access(player, owner);
        if (!owner.equals(store.station(station))) return null;
        var bank = store.banks.get(owner);
        var shared = bank == null ? null : bank.frequency(player.server);
        return shared != null && !shared.getPlayerAccess(player).canUse() ? null : bank;
    }

    /** Originals are stored and taken out at a workstation; a frequency bank needs its managers. */
    boolean manages() {
        if (station == null) return false;
        var shared = context.bank.frequency(player.server);
        return shared == null || shared.getPlayerAccess(player).isManager();
    }

    boolean valid() {
        if (player.isSpectator() || !player.isAlive() || player.hasDisconnected() || !validStation()) return false;
        if (bank() != context.bank || context.bank.revision != revision) return false;
        if (station != null) return station.getInstalledDevice() == device
                && ItemStack.matches(device, deviceSnapshot) && manager == manages();
        for (Gear slot : Gear.values()) {
            if (slot.find(player) != context.equipment.getOrDefault(slot, ItemStack.EMPTY)) return false;
        }
        return context.sourcesValid();
    }

    static void handle(ServerPlayer player, Request request) {
        if (player.isSpectator() || !player.isAlive()) return;
        if (request.session().equals(PhasePackets.START)) {
            switch (request.action()) {
                case PhasePackets.OPEN, PhasePackets.WHEEL -> {
                    // The device hub's phase button arrives here with the hub still open.
                    if (request.action() == PhasePackets.OPEN && player.containerMenu != player.inventoryMenu)
                        player.closeContainer();
                    open(player, null, request.action() == PhasePackets.WHEEL);
                }
                case PhasePackets.RESET -> reset(player);
                case PhasePackets.SHORTCUT -> shortcut(player, request.position(), request.shift());
            }
            return;
        }
        var session = OPEN.get(player.getUUID());
        if (session == null || session.player != player || !session.token.equals(request.session())) return;
        if (request.action() == PhasePackets.CLOSE) {
            close(session);
            return;
        }
        if (request.action() == PhasePackets.ASSEMBLY) {
            if (session.wheel) return;
            if (!session.validStation()) {
                close(session);
                PacketDistributor.sendToPlayer(player, View.closed(tr("stale")));
                return;
            }
            close(session);
            PacketDistributor.sendToPlayer(player, View.closed(Component.empty()));
            if (session.station != null) {
                session.station.openMenu(player, appeng.menu.locator.MenuLocators.forBlockEntity(session.station));
            } else {
                com.moakiee.ae2lt.menu.hub.DeviceHubHost.open(player, switch (session.gear) {
                    case HEAD -> 0;
                    case LEGS -> 2;
                    case FEET -> 3;
                    case GUN -> 4;
                    default -> 1;
                });
            }
            return;
        }
        if (request.action() == PhasePackets.CANCEL) {
            if (!session.valid()) {
                close(session);
                PacketDistributor.sendToPlayer(player, View.closed(tr("stale")));
                return;
            }
            session.confirm = "";
            session.status = Component.empty();
            session.failed = false;
            session.send();
            return;
        }
        boolean confirmed = request.action() == PhasePackets.CONFIRM;
        if (confirmed ? session.confirm.isEmpty() || session.pendingAction == null
                : request.action() < 0 || request.action() >= session.actions.size()) return;
        if (!session.valid()) {
            session.confirm = "";
            session.status = tr("stale");
            session.failed = true;
            if (!session.wheel && !session.localForge() && session.validStation() && session.bank() != null) {
                session.send();
            } else {
                close(session);
                player.displayClientMessage(session.status, true);
                if (!session.wheel) PacketDistributor.sendToPlayer(player, View.closed(session.status));
            }
            return;
        }
        session.status = Component.empty();
        session.prompt = Component.empty();
        String previous = confirmed ? session.confirm : "";
        // Page numbers change with every view, so a confirmation runs the action that asked for it.
        var handler = confirmed ? session.pendingAction : session.actions.get(request.action());
        var asked = confirmed ? session.pendingRequest : request;
        session.confirm = previous;
        boolean ok = handler.test(asked);
        boolean asking = !session.confirm.isEmpty() && !session.confirm.equals(previous);
        if (asking) {
            session.pendingAction = handler;
            session.pendingRequest = asked;
        } else {
            session.confirm = "";
            session.pendingAction = null;
        }
        session.failed = !ok && !asking;
        if (ok && session.localForge()) {
            var module = session.forge.originals.getFirst();
            if (ModuleInventory.mythic(session.device)) session.station.getDeviceInventory().setItemDirect(0, module.copy());
            else ModuleInventory.write(session.device, module);
            session.station.saveChangedInventory(session.station.getDeviceInventory());
        } else if (ok) {
            PhaseStorage.get(player).setDirty();
            PhaseRuntime.refresh(player);
        } else if (!asking && session.status.getString().isEmpty()) session.status = tr("failed");
        if (session.wheel) {
            close(session);
            if (!ok) player.displayClientMessage(asking ? session.prompt : session.status, true);
        } else session.send();
    }

    private static void shortcut(ServerPlayer player, int index, boolean shift) {
        if (index < 0 || index >= 8) return;
        var s = new PhaseSession(player, null, true);
        var store = PhaseStorage.get(player);
        var bank = s.bank();
        if (bank == null) return;
        s.context = new PhaseActions(player, s.owner, bank);
        var entries = new PhaseRows(s).build();
        if (index >= entries.size()) return;
        var row = entries.get(index);
        int action = row.action();
        if (action >= 0 && s.actions.get(action).test(new Request(PhasePackets.START, action, shift, "", 0))) {
            store.setDirty();
            PhaseRuntime.refresh(player);
            var key = index < s.context.profile.wheel.size() ? s.context.profile.wheel.get(index) : "";
            if (key.startsWith("p:") && row.state() >= 0 && s.context.profile.selected.equals(key.substring(2))) {
                player.displayClientMessage(tr("applied_phase", key.substring(2)), true);
            } else if (!key.startsWith("f:")) {
                var feedback = !s.status.getString().isBlank() ? s.status : row.title();
                player.displayClientMessage(feedback, true);
            }
        } else {
            var reason = !s.status.getString().isBlank() ? s.status
                    : row.hint().getString().lines().findFirst().filter(line -> !line.isBlank())
                    .<Component>map(Component::literal).orElseGet(() -> tr("failed"));
            player.displayClientMessage(reason, true);
        }
    }

    private static void reset(ServerPlayer player) {
        var tool = Gear.TOOL.find(player);
        if (tool.isEmpty() || Form.of(tool) == Form.AUTO) return;
        var id = tool.getOrDefault(ModDataComponents.PHASE_OWNER, player.getUUID());
        var store = PhaseStorage.get(player);
        var bank = store.access(player, id, true);
        if (bank != null && new PhaseActions(player, id, bank).form(Form.AUTO)) {
            store.setDirty();
            PhaseRuntime.refresh(player);
        }
    }

    /** Returns true once the player has confirmed {@code id}; until then the client shows {@code message}. */
    boolean confirm(String id, Component message) {
        if (confirm.equals(id)) return true;
        confirm = id;
        prompt = message;
        return false;
    }

    int action(Predicate<Request> handler) {
        actions.add(handler);
        return actions.size() - 1;
    }

    void send() {
        var bank = bank();
        if (bank == null) {
            close(this);
            if (!wheel) PacketDistributor.sendToPlayer(player, View.closed(tr("stale")));
            return;
        }
        context = new PhaseActions(player, owner, bank, station == null);
        snapshot();
        token = UUID.randomUUID();
        actions.clear();
        var builder = new PhaseRows(this);
        var forms = wheel ? builder.wheelForms() : List.<PhasePackets.Row>of();
        var rows = wheel ? builder.wheelPhases() : builder.build();
        var profile = context.profile;
        var tool = station == null ? context.current(Gear.TOOL).tool() : profile.get(Gear.TOOL).tool();
        int custom = wheel ? action(request -> context.apply("", builder.customTargets(), request.shift())) : -1;
        var ask = confirm.isEmpty() ? Component.empty() : prompt;
        PacketDistributor.sendToPlayer(player, new View(token, wheel, station != null, bankName(bank),
                profile.selected.isEmpty() ? tr("custom") : Component.literal(profile.selected),
                status, failed, ask, builder.gear(), rows, forms, custom, tool.a(), tool.b(), export));
        export = "";
    }

    private Component bankName(PhaseStorage.Bank bank) {
        if (localForge()) return forge.originals.getFirst().getHoverName();
        if (bank.frequency(player.server) != null) return tr("bank_frequency", bank.ownerName);
        return owner.equals(player.getUUID()) ? tr("bank_personal") : tr("bank_station", bank.ownerName);
    }

    boolean attach(Gear slot) {
        var stack = context.equipment.get(slot);
        if (station == null || !station.isPhaseWorkbench() || localForge() || stack == null
                || station.getInstalledDevice() != stack || Gear.of(stack) != slot) return false;
        var link = stack.get(ModDataComponents.PHASE_OWNER);
        if (link != null) {
            var module = com.moakiee.ae2lt.registry.ModItems.PHASE_MODULE.toStack();
            if (!hasRoom(module)) {
                status = tr("workbench.no_room");
                return false;
            }
            if (!confirm("detach" + slot, tr("confirm_detach"))) return false;
            if (!give(module)) {
                status = tr("workbench.no_room");
                return false;
            }
            stack.remove(ModDataComponents.PHASE_OWNER);
            PhaseRuntime.clear(stack);
        } else {
            if (hasEntityModules(stack, player.registryAccess())) return false;
            var module = com.moakiee.ae2lt.registry.ModItems.PHASE_MODULE.get();
            if (player.getInventory().findSlotMatchingItem(module.getDefaultInstance()) < 0) {
                status = tr("phase_module_missing");
                return false;
            }
            if (!confirm("attach" + slot, tr("confirm_attach"))) return false;
            int index = player.getInventory().findSlotMatchingItem(module.getDefaultInstance());
            if (index < 0 || bank() == null) {
                status = tr("phase_module_missing");
                return false;
            }
            player.getInventory().removeItem(index, 1);
            stack.set(ModDataComponents.PHASE_OWNER, owner);
            if (slot == Gear.TOOL) stack.set(appeng.api.ids.AEComponents.WIRELESS_LINK_TARGET,
                    GlobalPos.of(player.level().dimension(), station.getBlockPos()));
            var initial = PhaseResolver.capture(player.registryAccess(), slot, stack, PhaseProfile.Setup.DEFAULT);
            context.profile.current.putIfAbsent(slot, initial);
            context.profile.custom.putIfAbsent(slot, initial);
        }
        station.saveChangedInventory(station.getDeviceInventory());
        return true;
    }

    public static boolean hasEntityModules(ItemStack stack, net.minecraft.core.HolderLookup.Provider registries) {
        var adapter = com.moakiee.ae2lt.blockentity.workbench.DeviceWorkbenchAdapters.get(stack).orElse(null);
        if (adapter != null) {
            if (!adapter.listModuleEntries(stack, registries).isEmpty()) return true;
            for (var spec : adapter.structuralSlots()) {
                if (!adapter.getStructuralSlot(stack, registries, spec).isEmpty()) return true;
            }
        }
        return stack.has(ModDataComponents.LOCAL_ENCHANTMENTS)
                || stack.has(ModDataComponents.EQUIPPED_ENCHANTMENT_MODULE)
                || stack.has(ModDataComponents.EQUIPPED_MYTHIC_MODULE);
    }

    boolean hasRoom(ItemStack stack) {
        var inventory = player.getInventory();
        return inventory.getFreeSlot() >= 0 || inventory.getSlotWithRemainingSpace(stack) >= 0;
    }

    boolean give(ItemStack stack) {
        var inventory = player.getInventory();
        var copy = stack.copy();
        return hasRoom(copy) && inventory.add(copy) && copy.isEmpty();
    }
}
