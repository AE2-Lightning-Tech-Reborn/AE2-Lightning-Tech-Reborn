package com.moakiee.ae2lt.logic.tianshu.terminal;

import static com.moakiee.ae2lt.logic.tianshu.terminal.SupplyRule.*;

import appeng.api.config.Actionable;
import appeng.api.ids.AEComponents;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.*;
import appeng.items.storage.ViewCellItem;
import appeng.me.helpers.PlayerSource;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWirelessIngredientSource;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.part.TianshuCraftingTerminalPart;
import com.moakiee.ae2lt.registry.*;
import de.mari_023.ae2wtlib.api.registration.WTDefinition;
import de.mari_023.ae2wtlib.api.terminal.ItemWUT;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

/** A live grant binds one player and one physical source to one grid. Editing rules needs no grant. */
@EventBusSubscriber(modid = "ae2lt")
public final class PersonalSupply {
    public static final int MAX_RULES = 128;
    public static final int XP_PAGE = MAX_RULES + 1;
    public static final int NEW_RULE_PAGE = MAX_RULES + 2;

    public record Access(SupplyProfile profile, IGridNode node, MEStorage storage, IEnergySource energy,
                         IActionSource source, Predicate<AEKey> visible) {
        public ServerPlayer player() { return profile.player; }
        public String id() { return profile.id; }
        public boolean wireless() { return profile.wireless(); }
    }
    public record Edit(String op, int slot, int low, int target, int high, int flags, int index, int version,
                       long mask, String marker) {
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Edit> STREAM_CODEC =
                net.minecraft.network.codec.StreamCodec.of((buf, edit) -> {
                    buf.writeUtf(edit.op);
                    buf.writeVarInt(edit.slot);
                    buf.writeVarInt(edit.low);
                    buf.writeVarInt(edit.target);
                    buf.writeVarInt(edit.high);
                    buf.writeVarInt(edit.flags);
                    buf.writeVarInt(edit.index);
                    buf.writeVarInt(edit.version);
                    buf.writeLong(edit.mask);
                    buf.writeUtf(edit.marker);
                }, buf -> new Edit(buf.readUtf(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readLong(),
                        buf.readUtf()));
        public Edit(String op, int slot, int low, int target, int high, int flags, int index, int version) {
            this(op, slot, low, target, high, flags, index, version, MAIN, "");
        }
    }

    private static final class Grant implements ContainerListener {
        final ServerPlayer player;
        final String id;
        final IGrid grid;
        final boolean wireless;
        UUID version;
        long watched;
        long dirty;
        AbstractContainerMenu observed;
        boolean busy;

        Grant(Access access) {
            player = access.player();
            id = access.id();
            grid = access.node.getGrid();
            wireless = access.wireless();
            refresh(access.profile);
        }

        void refresh(SupplyProfile profile) {
            version = profile.version();
            watched = 0;
            if (profile.rules.getBooleanOr("configured", false)) {
                for (var entry : profile.items()) {
                    var row = (CompoundTag) entry;
                    if ((row.getIntOr("flags", 0) & ENABLED) != 0) watched |= row.getLongOr("mask", 0L) & ALL;
                }
            }
            dirty = watched;
        }

        void observe(@Nullable AbstractContainerMenu menu) {
            if (observed == menu) return;
            if (observed != null) observed.removeSlotListener(this);
            observed = menu;
            if (menu != null) {
                menu.addSlotListener(this);
                dirty = watched;
            }
        }

        boolean matches(SupplyProfile profile) {
            return player == profile.player && id.equals(profile.id) && Objects.equals(version, profile.version());
        }

        @Override public void slotChanged(AbstractContainerMenu menu, int slotIndex, ItemStack stack) {
            if (busy || watched == 0) return;
            var slot = menu.getSlot(slotIndex);
            int index = slot.container == player.getInventory() ? slot.getContainerSlot()
                    : menu instanceof TianshuCraftingTermMenu terminal ? terminal.supplyEquipmentIndex(slot) : -1;
            if (index >= 0 && index <= 40) dirty |= watched & (1L << index);
        }

        @Override public void dataChanged(AbstractContainerMenu menu, int index, int value) {}
    }

    private static final Map<UUID,Grant> grants = new HashMap<>();
    private static final Map<UUID,Set<UUID>> orders = new HashMap<>();

    @Nullable
    public static SupplyProfile profile(TianshuCraftingTerminalHost host, ServerPlayer player) {
        if (host instanceof TianshuWirelessCraftingTermMenuHost wireless) {
            if (!wireless.isValid()) return null;
            var stack = wireless.getItemStack();
            if (!isCraftingTerminal(stack)) return null;
            if (!stack.has(ModDataComponents.SUPPLY_ID.get())) {
                stack.set(ModDataComponents.SUPPLY_ID.get(), UUID.randomUUID());
                player.getInventory().setChanged();
            }
            return new SupplyProfile(player, wirelessId(stack), stack);
        }
        if (host instanceof TianshuCraftingTerminalPart part) {
            var id = player.level().dimension().identifier() + "/" + part.getBlockEntity().getBlockPos().asLong() + "/" + part.getSide();
            return new SupplyProfile(player, id, ItemStack.EMPTY);
        }
        return null;
    }

    private static boolean isCraftingTerminal(ItemStack stack) {
        return stack.is(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get()) || stack.getItem() instanceof ItemWUT
                && WTDefinition.exists("tianshu_crafting") && stack.has(WTDefinition.of("tianshu_crafting").componentType());
    }

    private static String wirelessId(ItemStack stack) {
        // Preserve the old bound key for migration and player-owned transfers.
        return stack.get(ModDataComponents.SUPPLY_ID) + "/" + Objects.toString(stack.get(AEComponents.WIRELESS_LINK_TARGET), "unbound");
    }

    private static boolean active(Access a) {
        var grant = grants.get(a.player().getUUID());
        return grant != null && grant.grid == a.node.getGrid() && grant.matches(a.profile);
    }

    private static void cancel(UUID player) {
        var ids = orders.remove(player);
        if (ids != null) ids.forEach(RefillOrders::cancel);
    }

    private static void revoke(UUID id) {
        var grant = grants.remove(id);
        if (grant != null) grant.observe(null);
        cancel(id);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        revoke(event.getEntity().getUUID());
    }

    @SubscribeEvent public static void clone(PlayerEvent.Clone event) {
        var data = event.getOriginal().getPersistentData();
        if (data.contains(SupplyProfile.ROOT)) {
            event.getEntity().getPersistentData().put(SupplyProfile.ROOT, data.getCompoundOrEmpty(SupplyProfile.ROOT).copy());
        }
        revoke(event.getEntity().getUUID());
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        for (var id : List.copyOf(grants.keySet())) revoke(id);
        orders.clear();
        RefillOrders.stop();
    }

    @Nullable private static Access resolve(ServerPlayer player, Grant grant) {
        if (player != grant.player || player.isSpectator() || player.isRemoved()) return null;
        Access access = null;
        if (player.containerMenu instanceof TianshuCraftingTermMenu menu) access = menu.supplyAccess();
        else if (grant.wireless && player.containerMenu == player.inventoryMenu) {
            for (var locator : TianshuWirelessIngredientSource.locate(player)) {
                var stack = locator.locateItem(player);
                if (!isCraftingTerminal(stack) || !stack.has(ModDataComponents.SUPPLY_ID)
                        || !grant.id.equals(wirelessId(stack))) continue;
                var host = TianshuWirelessIngredientSource.open(player, locator);
                if (host == null || host.getInventory() == null || !host.getActionableNode().isActive()
                        || host.getActionableNode().getGrid() != grant.grid) break;
                var views = new ArrayList<ItemStack>();
                host.getViewCellStorage().forEach(views::add);
                var filter = ViewCellItem.createItemFilter(views);
                access = new Access(new SupplyProfile(player, grant.id, stack), host.getActionableNode(),
                        host.getInventory(), host, new PlayerSource(player, host), key -> filter == null || filter.isListed(key));
                break;
            }
        }
        return access != null && active(access) ? access : null;
    }

    public static boolean watching(ServerPlayer player) {
        var grant = grants.get(player.getUUID());
        return grant != null && grant.player == player && !grant.busy;
    }

    public static void consumed(ServerPlayer player, int slot, AEItemKey before, boolean regular, boolean totem) {
        var grant = grants.get(player.getUUID());
        if (grant == null || grant.busy || slot < 0 || slot > 40 || !totem && !player.isAlive()) return;
        grant.busy = true;
        try {
            var access = resolve(player, grant);
            if (access == null || !settle(access)) return;
            var profile = access.profile;
            if (profile.rules.getBooleanOr("configured", false)) new SupplyEngine(profile).run(access, 1L << slot, before, null);
            if (regular && !totem && profile.rules.getBooleanOr("regular", false) && !profile.state.contains("pending")
                    && !profile.state.contains("pendingFluid") && !SupplyEngine.managed(profile, slot, before)) {
                SupplyItems.regular(access, slot, before);
            }
        } finally {
            grant.busy = false;
        }
    }

    private static boolean settle(Access access) {
        return SupplyItems.settle(access) && SupplyFluids.settle(access);
    }

    @SubscribeEvent public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) process(player, player.tickCount % 20 == 0, false);
    }

    public static void afterClick(ServerPlayer player) {
        process(player, false, true);
    }

    private static void process(ServerPlayer player, boolean audit, boolean click) {
        var id = player.getUUID();
        var grant = grants.get(id);
        if (grant == null || grant.busy || grant.player != player) return;
        grant.observe(player.containerMenu == player.inventoryMenu || player.containerMenu instanceof TianshuCraftingTermMenu
                ? player.containerMenu : null);
        if (!audit && grant.dirty == 0) return;
        if (!player.isAlive()) {
            cancel(id);
            return;
        }
        long changed = audit ? ALL : grant.dirty;
        grant.dirty = 0;
        grant.busy = true;
        try {
            var menu = player.containerMenu;
            int before = player.getInventory().getTimesChanged();
            var access = resolve(player, grant);
            if (access == null || !settle(access)) { cancel(id); return; }
            var profile = access.profile;
            if (audit) runExperience(access);
            if (!profile.rules.getBooleanOr("configured", false) || profile.items().isEmpty()) { cancel(id); return; }
            Set<UUID> requested = audit ? new HashSet<>() : null;
            new SupplyEngine(profile).run(access, changed, null, requested);
            if (menu == player.containerMenu) {
                if (menu instanceof TianshuCraftingTermMenu terminal) terminal.invalidateSupply();
                if (click && before != player.getInventory().getTimesChanged()) menu.broadcastChanges();
            }
            if (audit) {
                var previous = requested.isEmpty() ? orders.remove(id) : orders.put(id, requested);
                if (previous != null) for (var owner : previous) if (!requested.contains(owner)) RefillOrders.cancel(owner);
            }
        } finally {
            grant.busy = false;
        }
    }

    private static void runExperience(Access access) {
        var profile = access.profile;
        var player = profile.player;
        var data = profile.state;
        long goal = xpGoal(profile);
        if (goal == 0) data.remove("direction");
        if (goal != 0 || data.getLongOr("mb", 0L) > 0) {
            long balance = ExperienceBalance.points(player.experienceLevel,player.experienceProgress);
            long moved = ExperienceBalance.transfer(access,data,balance+goal);
            data.putLong("last",moved);
            data.putInt("direction",Long.signum(goal-moved));
            data.putLong("short",Math.abs(goal-moved));
        }
    }

    private static long xpGoal(SupplyProfile profile) {
        var data = profile.rules;
        if (!data.getBooleanOr("experience", false)) return 0;
        var player = profile.player;
        int flags=data.getIntOr("flags", 0), prior=profile.state.getIntOr("direction", 0);
        long change=ExperienceBalance.start(data.getIntOr("target", 0))
                - ExperienceBalance.points(player.experienceLevel,player.experienceProgress);
        if (change > 0 && (flags & IN) != 0 && (prior > 0 || player.experienceLevel < data.getIntOr("low", 0))) return change;
        if (change < 0 && (flags & OUT) != 0 && (prior < 0 || player.experienceLevel >= data.getIntOr("high", 0))) return change;
        return 0;
    }

    static boolean valid(Edit e, int max, boolean xp) {
        return e.low >= 0 && e.target >= 0 && e.high >= 0 && e.low <= max && e.target <= max && e.high <= max
                && ((e.flags & IN) == 0 || e.low <= e.target)
                && ((e.flags & OUT) == 0 || (xp ? e.high > e.target : e.high >= e.target));
    }

    public static void edit(Access a, Edit e, int anvilCost) {
        edit(a.profile, a, e, anvilCost);
    }

    public static void edit(SupplyProfile profile, @Nullable Access a, Edit e, int anvilCost) {
        if (e == null || e.op == null || e.op.length() > 24 || e.flags < 0 || e.flags > 255) return;
        var p = profile.player;
        var id = p.getUUID();
        var data = profile.state;
        if (e.version != data.getIntOr("revision", 0) && !e.op.equals("anvil")) return;
        if (a == null && !profile.wireless()) return;
        var rules = profile.rules;
        var list = profile.items();
        boolean changed = false;
        switch (e.op) {
            case "enable" -> {
                if (a == null) return;
                revoke(id);
                var grant = new Grant(a);
                grants.put(id, grant);
                grant.observe(p.containerMenu);
            }
            case "pause" -> {
                var grant = grants.get(id);
                if (grant == null || !grant.matches(profile)) return;
                revoke(id);
            }
            case "regular", "configured", "experience" -> {
                rules.putBoolean(e.op, !rules.getBooleanOr(e.op, false));
                if (e.op.equals("experience")) data.remove("direction");
                changed = true;
            }
            case "xp" -> {
                if ((e.flags & ~(IN | OUT)) != 0 || !valid(e, ExperienceBalance.MAX_LEVEL, true)) return;
                settings(rules, e);
                data.remove("direction");
                changed = true;
            }
            case "drop" -> {
                if (e.index < 0 || e.index >= list.size()) return;
                profile.remove(e.index);
                changed = true;
            }
            case "up", "down" -> {
                int to = e.index + (e.op.equals("up") ? -1 : 1);
                if (e.index < 0 || e.index >= list.size() || to < 0 || to >= list.size()) return;
                profile.moveRow(e.index, to);
                changed = true;
            }
            case "item", "update", "replace" -> {
                if (!SupplyRule.save(profile, a != null, e)) return;
                changed = true;
            }
            case "toggle" -> {
                if (e.index < 0 || e.index >= list.size()) return;
                var row = list.getCompoundOrEmpty(e.index);
                row.putInt("flags", row.getIntOr("flags", 0) ^ ENABLED);
                changed = true;
            }
            case "once" -> {
                if (a == null) return;
                if (!p.containerMenu.getCarried().isEmpty() || !settle(a)) return;
                new SupplyEngine(profile).run(a, ALL, null, null);
            }
            case "in1","in10","out1","out10","allIn","allOut","to","top","anvil" -> {
                if (a == null || e.flags != 0 && ExperienceBalance.levelDelta(e.op, e.flags) == 0) return;
                if (e.op.equals("anvil") && anvilCost <= 0) return;
                if ((e.op.equals("top") || e.op.equals("to")) && (e.target<0 || e.target>ExperienceBalance.MAX_LEVEL)) return;
                long before = ExperienceBalance.points(p.experienceLevel,p.experienceProgress);
                long goal = ExperienceBalance.target(p.experienceLevel, p.experienceProgress,
                        e.op.equals("anvil") ? "top" : e.op, e.op.equals("anvil") ? anvilCost : e.target, e.flags);
                long moved = ExperienceBalance.transfer(a,data,goal);
                data.putLong("last",moved);
                data.putLong("short",e.op.equals("allOut") ? 0 : Math.abs(goal-before-moved));
                data.remove("direction");
            }
            default -> { return; }
        }
        if (changed) {
            var grant = grants.get(id);
            boolean authorized = grant != null && grant.matches(profile);
            profile.saveRules();
            // Only this holder's own edits can carry an existing grant forward.
            if (authorized) {
                grant.refresh(profile);
                cancel(id);
            }
        }
        data.putInt("revision", data.getIntOr("revision", 0)+1);
    }

    private static void settings(CompoundTag row, Edit edit) {
        row.putInt("low",edit.low); row.putInt("target",edit.target); row.putInt("high",edit.high); row.putInt("flags",edit.flags);
    }

    public static String summary(Access a, int index) {
        return summary(a.profile, a, index);
    }

    public static String summary(SupplyProfile profile, @Nullable Access a, int index) {
        var data = profile.state;
        var rules = profile.rules;
        var list = profile.items();
        var out = new CompoundTag();
        for (var k : List.of("flags", "target", "low", "high", "regular", "configured", "experience"))
            if (rules.contains(k)) out.put(k, rules.get(k).copy());
        for (var k : List.of("revision", "last", "mb", "pendingCount", "short"))
            if (data.contains(k)) out.put(k, data.get(k).copy());
        out.putInt("index", index);
        out.putBoolean("online", a != null);
        var grant = grants.get(profile.player.getUUID());
        out.putBoolean("active", a != null ? active(a) : grant != null && grant.matches(profile));
        out.putInt("size", list.size());
        if (a != null && (index < 0 || index == XP_PAGE)) {
            out.putLong("autoXp", xpGoal(profile));
            var xp = LiquidExperience.key();
            out.putLong("network", a.visible.test(xp) ? StorageHelper.poweredExtraction(a.energy,a.storage,xp,
                    Integer.MAX_VALUE * 20L,a.source,Actionable.SIMULATE) : 0);
            out.putLong("deposit", a.visible.test(xp) && (a.player().experienceLevel>0 || a.player().experienceProgress>0) ? StorageHelper.poweredInsert(a.energy,a.storage,xp,
                    ExperienceBalance.points(a.player().experienceLevel,a.player().experienceProgress)*20,a.source,Actionable.SIMULATE) : 0);
        }
        if (index >= 0 && (index < XP_PAGE || index == NEW_RULE_PAGE)) new SupplyEngine(profile).describe(out, index, a);
        return out.toString();
    }
}
