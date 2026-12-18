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
    String pendingGemReplace = "";
    String pendingAffixReplace = "";
    String expandedGemType = "";
    boolean filterCompatibleGems;
    Component status = Component.empty();

    PhaseSession(ServerPlayer player, OverloadDeviceWorkbenchBlockEntity station, boolean wheel) {
        this.player = player;
        this.station = station;
        this.wheel = wheel;
        var equipment = Gear.equipped(player);
        gear = equipment.keySet().stream().findFirst().orElse(Gear.TOOL);
        owner = player.getUUID();
        for (var stack : equipment.values()) {
            var link = stack.get(ModDataComponents.PHASE_OWNER);
            if (link != null && PhaseStorage.get(player).access(player, link) != null) {
                owner = link;
                break;
            }
        }
        selected.add(gear);
    }

    public static void open(ServerPlayer player, OverloadDeviceWorkbenchBlockEntity station, boolean wheel) {
        var previous = OPEN.remove(player.getUUID());
        if (previous != null) PhaseOrders.cancelSession(previous);
        var session = new PhaseSession(player, station, wheel);
        if (!session.validStation() || player.isSpectator()) return;
        OPEN.put(player.getUUID(), session);
        session.send();
    }

    static boolean isOpen(PhaseSession session) {
        return session != null && OPEN.get(session.player.getUUID()) == session;
    }

    static void registerForTest(PhaseSession session) {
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
            if (orderPresets.contains(preset.name())) list.add(preset);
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
        return station.getLevel() == player.level() && !station.isRemoved()
                && player.canInteractWithBlock(pos, 0) && player.level().getBlockEntity(pos) == station
                && PlayerWorldActions.mayConfigure(player, player.serverLevel(), pos);
    }

    boolean valid() {
        if (player.isSpectator() || !player.isAlive() || player.hasDisconnected() || !validStation()) return false;
        if (PhaseStorage.get(player).access(player, owner) != context.bank || context.bank.revision != revision) return false;
        for (Gear slot : Gear.values()) {
            if (slot.find(player) != context.equipment.getOrDefault(slot, ItemStack.EMPTY)) return false;
        }
        return true;
    }

    static void handle(ServerPlayer player, Request request) {
        if (player.isSpectator() || !player.isAlive()) return;
        if (request.session().equals(PhasePackets.START)) {
            switch (request.action()) {
                case PhasePackets.OPEN, PhasePackets.WHEEL -> open(player, null, request.action() == PhasePackets.WHEEL);
                case PhasePackets.RESET -> reset(player);
                case PhasePackets.SHORTCUT -> shortcut(player, request.position());
            }
            return;
        }
        var session = OPEN.get(player.getUUID());
        if (session == null || session.player != player || !session.token.equals(request.session())) return;
        if (request.action() == PhasePackets.CLOSE) {
            close(session);
            return;
        }
        if (request.action() < 0 || request.action() >= session.actions.size()) return;
        if (!session.valid()) {
            session.confirm = "";
            session.pendingGemReplace = "";
            session.pendingAffixReplace = "";
            session.status = tr("stale");
            if (!session.wheel && session.validStation() && PhaseStorage.get(player).access(player, session.owner) != null) {
                session.send();
            } else {
                close(session);
                player.displayClientMessage(session.status, true);
                if (!session.wheel) PacketDistributor.sendToPlayer(player, new View(PhasePackets.START, false, false,
                        session.status, List.of(), -1, 0, 0, ""));
            }
            return;
        }
        session.status = Component.empty();
        String previous = session.confirm;
        String prevGem = session.pendingGemReplace;
        String prevAffix = session.pendingAffixReplace;
        boolean ok = session.actions.get(request.action()).test(request);
        if (session.confirm.equals(previous)) session.confirm = "";
        if (session.pendingGemReplace.equals(prevGem) && !prevGem.isEmpty()) session.pendingGemReplace = "";
        if (session.pendingAffixReplace.equals(prevAffix) && !prevAffix.isEmpty()) session.pendingAffixReplace = "";
        if (ok) {
            PhaseStorage.get(player).setDirty();
            PhaseRuntime.refresh(player);
        } else if (session.status.getString().isEmpty()) session.status = tr("failed");
        if (session.wheel) {
            close(session);
            if (!ok) player.displayClientMessage(session.status, true);
        } else session.send();
    }

    private static void shortcut(ServerPlayer player, int index) {
        if (index < 0 || index >= 8) return;
        var s = new PhaseSession(player, null, true);
        var store = PhaseStorage.get(player);
        var bank = store.access(player, s.owner);
        if (bank == null) return;
        s.context = new PhaseActions(player, s.owner, bank);
        var entries = new PhaseRows(s).build();
        if (index >= entries.size()) return;
        int action = entries.get(index).click();
        if (action >= 0 && s.actions.get(action).test(new Request(PhasePackets.START, action, false, "", 0))) {
            store.setDirty();
            PhaseRuntime.refresh(player);
        } else player.displayClientMessage(tr("failed"), true);
    }

    private static void reset(ServerPlayer player) {
        var tool = Gear.TOOL.find(player);
        if (tool.isEmpty() || Form.of(tool) == Form.AUTO) return;
        var id = tool.getOrDefault(ModDataComponents.PHASE_OWNER, player.getUUID());
        var store = PhaseStorage.get(player);
        var bank = store.access(player, id);
        if (bank != null && new PhaseActions(player, id, bank).form(Form.AUTO)) {
            store.setDirty();
            PhaseRuntime.refresh(player);
        }
    }

    boolean confirm(String id, Component message) {
        if (confirm.equals(id)) return true;
        confirm = id;
        status = message;
        return false;
    }

    int action(Predicate<Request> handler) {
        actions.add(handler);
        return actions.size() - 1;
    }

    void send() {
        var store = PhaseStorage.get(player);
        store.own(player);
        var bank = store.access(player, owner);
        if (bank == null) return;
        context = new PhaseActions(player, owner, bank);
        revision = bank.revision;
        token = UUID.randomUUID();
        actions.clear();
        var rows = new PhaseRows(this).build();
        var profile = context.profile;
        var tool = profile.get(Gear.TOOL).tool();
        var title = Component.literal(bank.ownerName + "  /  ").append(gear.item().getDescription()).append("  /  ")
                .append(profile.selected.isEmpty() ? tr("custom") : Component.literal(profile.selected));
        if (!status.getString().isEmpty()) title = status.copy();
        int custom = action(r -> context.apply("", profile.custom, false));
        PacketDistributor.sendToPlayer(player, new View(token, wheel, station != null, title, rows, custom,
                tool.a(), tool.b(), export));
        export = "";
    }

    boolean attach(Gear slot) {
        var stack = context.equipment.get(slot);
        if (station == null || stack == null) return false;
        var store = PhaseStorage.get(player);
        var link = stack.get(ModDataComponents.PHASE_OWNER);
        if (link != null) {
            if (!confirm("detach" + slot, tr("confirm_detach"))) return false;
            var module = com.moakiee.ae2lt.registry.ModItems.PHASE_MODULE.toStack();
            if (!give(module)) return false;
            stack.remove(ModDataComponents.PHASE_OWNER);
            PhaseRuntime.clear(stack);
        } else {
            if (!confirm("attach" + slot, tr("confirm_attach"))) return false;
            var module = com.moakiee.ae2lt.registry.ModItems.PHASE_MODULE.get();
            int index = player.getInventory().findSlotMatchingItem(module.getDefaultInstance());
            if (index < 0 || store.access(player, owner) == null) return false;
            player.getInventory().removeItem(index, 1);
            stack.set(ModDataComponents.PHASE_OWNER, owner);
            if (slot == Gear.TOOL) stack.set(appeng.api.ids.AEComponents.WIRELESS_LINK_TARGET,
                    GlobalPos.of(player.level().dimension(), station.getBlockPos()));
            var initial = PhaseResolver.capture(player.registryAccess(), slot, stack, PhaseProfile.Setup.DEFAULT);
            context.profile.current.putIfAbsent(slot, initial);
            context.profile.custom.putIfAbsent(slot, initial);
        }
        return true;
    }

    boolean give(ItemStack stack) {
        var inventory = player.getInventory();
        var copy = stack.copy();
        return (inventory.getFreeSlot() >= 0 || inventory.getSlotWithRemainingSpace(copy) >= 0)
                && inventory.add(copy) && copy.isEmpty();
    }
}
