package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.config.Actionable;
import appeng.api.ids.AEComponents;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.*;
import appeng.items.storage.ViewCellItem;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.me.helpers.PlayerSource;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWirelessIngredientSource;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import com.moakiee.ae2lt.item.SmartFilterItem;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.part.TianshuCraftingTerminalPart;
import com.moakiee.ae2lt.registry.*;
import de.mari_023.ae2wtlib.api.registration.WTDefinition;
import de.mari_023.ae2wtlib.api.terminal.ItemWUT;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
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
    // 0..127 select item rules. The XP editor shares the personal supply menu subscription.
    public static final int XP_PAGE = 128;

    public record Access(SupplyProfile profile, IGridNode node, MEStorage storage, IEnergySource energy,
                         IActionSource source, Predicate<AEKey> visible) {
        public ServerPlayer player() { return profile.player; }
        public String id() { return profile.id; }
        public boolean wireless() { return profile.wireless(); }
    }
    public record Edit(String op, int slot, int low, int target, int high, int flags, int index, int version) {}
    private record Grant(String id, IGrid grid, boolean wireless, @Nullable UUID version) {
        boolean matches(SupplyProfile profile) {
            return id.equals(profile.id) && Objects.equals(version, profile.version());
        }
    }
    private record Bulk(String id, int epoch, Rules rules) {}
    private static final Map<UUID,Grant> grants = new HashMap<>();
    private static final Map<UUID,Set<UUID>> orders = new HashMap<>();
    private static final Map<UUID,Long> cooldown = new HashMap<>();
    private static final Map<UUID,Bulk> bulk = new HashMap<>();
    private static final int IN = 1, OUT = 2, CRAFT = 4, HOTBAR = 8, ENABLED = 16;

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
            var id = player.level().dimension().location() + "/" + part.getBlockEntity().getBlockPos().asLong() + "/" + part.getSide();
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

    public static void pause(Player player) {
        cooldown.put(player.getUUID(), player.level().getGameTime() + 20);
    }
    private static void cancel(UUID player) {
        var ids = orders.remove(player);
        if (ids != null) ids.forEach(RefillOrders::cancel);
        bulk.remove(player);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        var id = event.getEntity().getUUID();
        cancel(id); grants.remove(id); cooldown.remove(id);
    }
    @SubscribeEvent public static void clone(PlayerEvent.Clone event) {
        var data = event.getOriginal().getPersistentData();
        if (data.contains(SupplyProfile.ROOT)) {
            event.getEntity().getPersistentData().put(SupplyProfile.ROOT, data.getCompound(SupplyProfile.ROOT).copy());
        }
        cancel(event.getEntity().getUUID());
        grants.remove(event.getEntity().getUUID());
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        grants.clear(); bulk.clear(); orders.clear(); cooldown.clear(); RefillOrders.stop();
    }

    @SubscribeEvent public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0) return;
        var id = player.getUUID();
        var grant = grants.get(id);
        if (grant == null) return;
        if (!player.isAlive() || player.isSpectator() || !player.containerMenu.getCarried().isEmpty()
                || cooldown.getOrDefault(id,0L) > player.level().getGameTime()) { cancel(id); return; }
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
        if (access == null || !active(access)) { cancel(id); return; }
        var profile = access.profile;
        if (!configured(profile)) { cancel(id); return; }
        var data = profile.state;
        long goal = xpGoal(profile);
        if (goal == 0) data.remove("direction");
        if (data.getBoolean("hold")) {
            if (data.getLong("mb") > 0) {
                long balance = ExperienceBalance.points(player.experienceLevel,player.experienceProgress);
                ExperienceBalance.transfer(access,data,balance);
            }
        } else if (goal != 0 || data.getLong("mb") > 0) {
            long balance = ExperienceBalance.points(player.experienceLevel,player.experienceProgress);
            long moved = ExperienceBalance.transfer(access,data,balance+goal);
            data.putLong("last",moved);
            data.putInt("direction",Long.signum(goal-moved));
            data.putLong("short",Math.abs(goal-moved));
        }
        if (data.contains("pending") || !profile.items().isEmpty() || profile.rules.contains("bulk")) run(access, false);
    }

    private static boolean configured(SupplyProfile profile) {
        var data = profile.rules;
        if (profile.state.contains("pending") || profile.state.getLong("mb") > 0
                || (data.getInt("flags") & (IN | OUT)) != 0 || data.contains("bulk")) return true;
        for (var entry : data.getList("items",Tag.TAG_COMPOUND)) {
            int flags=((CompoundTag)entry).getInt("flags");
            if ((flags & ENABLED) != 0 && (flags & (IN | OUT)) != 0) return true;
        }
        return false;
    }

    private static long xpGoal(SupplyProfile profile) {
        var data = profile.rules;
        var player = profile.player;
        int flags=data.getInt("flags"), prior=profile.state.getInt("direction");
        long change=ExperienceBalance.start(data.getInt("target"))
                - ExperienceBalance.points(player.experienceLevel,player.experienceProgress);
        if (change > 0 && (flags & IN) != 0 && (prior > 0 || player.experienceLevel < data.getInt("low"))) return change;
        if (change < 0 && (flags & OUT) != 0 && (prior < 0 || player.experienceLevel >= data.getInt("high"))) return change;
        return 0;
    }

    public static void manual(Access a, AEItemKey key, int delta) {
        if (a == null || delta == 0 || key == null || !active(a)) return;
        var list = a.profile.items();
        for (int i = 0; i < list.size(); i++) {
            var row = list.getCompound(i);
            var state = a.profile.rowState(i);
            if (!key.equals(key(a.player(),row))) continue;
            if ((row.getInt("flags") & ENABLED) == 0) return;
            int count=a.player().getInventory().items.stream().filter(key::matches).mapToInt(ItemStack::getCount).sum();
            if (key.matches(a.player().containerMenu.getCarried())) count+=a.player().containerMenu.getCarried().getCount();
            if (direction(row,state,count)*Integer.signum(delta)<0) {
                state.putBoolean("hold",true);
                state.putString("status","heldItem");
                cancel(a.player().getUUID());
            }
            return;
        }
        if (delta>0 && a.profile.rules.contains("bulk") && bulk(a).matcher().test(key)) a.profile.state.putBoolean("bulkHeld",true);
    }

    private static Rules bulk(Access a) {
        var id=a.player().getUUID();
        var cached=bulk.get(id);
        if(cached==null || !cached.id.equals(a.id()) || cached.epoch!=SmartFilterItem.epoch()) {
            cached=new Bulk(a.id(),SmartFilterItem.epoch(),SmartFilterItem.compile(a.profile.rules.getCompound("bulk"),a.player().registryAccess()));
            bulk.put(id,cached);
        }
        return cached.rules;
    }

    private static boolean valid(Edit e, int max, boolean xp) {
        return e.low >= 0 && e.target >= 0 && e.high >= 0 && e.low <= max && e.target <= max && e.high <= max
                && ((e.flags & IN) == 0 || e.low <= e.target)
                && ((e.flags & OUT) == 0 || (xp ? e.high > e.target : e.high >= e.target));
    }

    public static void edit(Access a, Edit e, int anvilCost) {
        edit(a.profile, a, e, anvilCost);
    }

    public static void edit(SupplyProfile profile, @Nullable Access a, Edit e, int anvilCost) {
        if (e == null || e.op == null || e.op.length() > 24 || e.flags < 0 || e.flags > 31) return;
        var p = profile.player;
        var id = p.getUUID();
        var data = profile.state;
        if (e.version != data.getInt("revision") && !e.op.equals("anvil")) return;
        if (a == null && !profile.wireless()) return;
        profile.beginEdit();
        var rules = profile.rules;
        var list = profile.items();
        boolean changed = false;
        switch (e.op) {
            case "enable" -> {
                if (a == null) return;
                cancel(id);
                grants.put(id, new Grant(a.id(), a.node.getGrid(), a.wireless(), profile.version()));
                pause(p);
            }
            case "pause" -> {
                var grant = grants.get(id);
                if (grant == null || !grant.matches(profile)) return;
                grants.remove(id);
                cancel(id);
            }
            case "resume" -> data.remove("hold");
            case "xp" -> {
                if ((e.flags & ~(IN | OUT)) != 0 || !valid(e, ExperienceBalance.MAX_LEVEL, true)) return;
                settings(rules, e);
                data.remove("hold");
                data.remove("direction");
                changed = true;
            }
            case "lock" -> {
                if (e.slot < 0 || e.slot >= 36) return;
                rules.putLong("locks", rules.getLong("locks") ^ 1L << e.slot);
                changed = true;
            }
            case "drop" -> {
                if (e.index < 0 || e.index >= list.size()) return;
                profile.remove(e.index);
                changed = true;
            }
            case "bulkResume" -> data.remove("bulkHeld");
            case "clearBulk" -> {
                rules.remove("bulk");
                bulk.remove(id);
                data.remove("bulkHeld");
                changed = true;
            }
            case "item", "update" -> {
                if (!valid(e, 65536, false) || (e.flags & CRAFT) != 0 && (e.flags & IN) == 0) return;
                int index = e.index;
                if (e.op.equals("item")) {
                    if (e.slot < -2 || e.slot >= 36) return;
                    ItemStack sample;
                    if (e.slot == -2) {
                        if (a == null || !(p.containerMenu instanceof TianshuCraftingTermMenu menu)
                                || !(menu.sampleKey() instanceof AEItemKey selected)) return;
                        sample = selected.toStack();
                    } else sample = e.slot == -1 ? p.containerMenu.getCarried() : p.getInventory().getItem(e.slot);
                    if (sample.isEmpty() || sample.getItem() instanceof WirelessTerminalItem) return;
                    if (sample.getItem() instanceof SmartFilterItem) {
                        var doc = SmartFilterItem.document(sample);
                        var compiled = SmartFilterItem.compile(doc, p.registryAccess());
                        if (compiled == Rules.ALL || compiled == Rules.INVALID) return;
                        rules.put("bulk", doc);
                        bulk.remove(id);
                        data.remove("bulkHeld");
                        changed = true;
                        break;
                    }
                    var key = AEItemKey.of(sample);
                    index = 0;
                    while (index < list.size() && !key.equals(key(p, list.getCompound(index)))) index++;
                    if (index == list.size()) {
                        if (list.size() >= XP_PAGE) return;
                        var row = new CompoundTag();
                        row.put("key", key.toTagGeneric(p.registryAccess()));
                        profile.add(row);
                    }
                }
                if (index < 0 || index >= list.size()) return;
                settings(list.getCompound(index), e);
                var state = profile.rowState(index);
                state.remove("direction");
                state.remove("hold");
                state.remove("status");
                changed = true;
            }
            case "toggle" -> {
                if (e.index < 0 || e.index >= list.size()) return;
                var state = profile.rowState(e.index);
                if (state.getBoolean("hold")) {
                    state.remove("hold");
                    state.remove("status");
                } else {
                    var row = list.getCompound(e.index);
                    row.putInt("flags", row.getInt("flags") ^ ENABLED);
                    changed = true;
                }
            }
            case "once" -> {
                if (a == null) return;
                run(a, true);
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
                if (Long.signum(moved)*Long.signum(xpGoal(profile)) < 0) data.putBoolean("hold",true);
                pause(p);
            }
            default -> { return; }
        }
        if (changed) {
            var grant = grants.get(id);
            boolean authorized = grant != null && grant.matches(profile);
            profile.saveRules();
            // Only this holder's own edits can carry an existing grant forward.
            if (authorized) {
                grants.put(id, new Grant(grant.id, grant.grid, grant.wireless, profile.version()));
                cancel(id);
            }
        }
        data.putInt("revision", data.getInt("revision")+1);
    }

    private static void settings(CompoundTag row, Edit edit) {
        row.putInt("low",edit.low); row.putInt("target",edit.target); row.putInt("high",edit.high); row.putInt("flags",edit.flags);
    }
    private static AEItemKey key(ServerPlayer p, CompoundTag row) {
        return AEKey.fromTagGeneric(p.registryAccess(), row.getCompound("key")) instanceof AEItemKey item ? item : null;
    }
    private static int direction(CompoundTag row, CompoundTag state, int count) {
        int flags = row.getInt("flags"), target = row.getInt("target"), prior = state.getInt("direction");
        if ((flags & IN) != 0 && (count < row.getInt("low") || prior > 0 && count < target)) return 1;
        if ((flags & OUT) != 0 && (count > row.getInt("high") || prior < 0 && count > target)) return -1;
        return 0;
    }
    private static boolean protectedSlot(ServerPlayer p, int i, long locks) {
        return p.getInventory().selected == i || (locks & 1L << i) != 0;
    }
    private static void run(Access a, boolean once) {
        var p = a.player();
        var inv = p.getInventory();
        var data = a.profile.state;
        long locks = a.profile.rules.getLong("locks");
        var list = a.profile.items();
        if (data.contains("pending")) {
            int count = data.getInt("pendingCount");
            if (count <= 0 || !(AEKey.fromTagGeneric(p.registryAccess(),data.getCompound("pending")) instanceof AEItemKey item)) {
                data.remove("pending");
                data.remove("pendingCount");
            } else {
                var remainder=item.toStack(count);
                for(int i=0;i<36 && !remainder.isEmpty();i++) {
                    if (protectedSlot(p,i,locks)) continue;
                    var current=inv.getItem(i);
                    if (!current.isEmpty() && !item.matches(current)) continue;
                    int restore=Math.clamp(remainder.getMaxStackSize()-current.getCount(),0,remainder.getCount());
                    if (restore>0) {
                        inv.setItem(i,item.toStack(current.getCount()+restore));
                        remainder.shrink(restore);
                    }
                }
                if (!remainder.isEmpty()) { data.putInt("pendingCount",remainder.getCount()); cancel(p.getUUID()); return; }
                data.remove("pending");
                data.remove("pendingCount");
            }
        }
        var counts = new HashMap<AEItemKey,Integer>();
        for (var stack : inv.items) if (!stack.isEmpty()) counts.merge(AEItemKey.of(stack),stack.getCount(),Integer::sum);
        var exact = new HashSet<AEItemKey>();
        var requested = new HashSet<UUID>();
        for (int i = 0; i < list.size(); i++) {
            var row = list.getCompound(i);
            var state = a.profile.rowState(i);
            var key = key(p,row);
            if (key == null || !exact.add(key)) continue;
            int flags = row.getInt("flags");
            if ((flags & ENABLED) == 0 || state.getBoolean("hold") || !a.visible.test(key)) continue;
            int count = counts.getOrDefault(key,0);
            int dir = direction(row,state,count);
            state.putInt("direction",dir);
            if (dir == 0) continue;
            int need = row.getInt("target") - count;
            int moved = move(a,key,need,locks,(flags & HOTBAR) != 0);
            state.putInt("last", moved);
            if (data.contains("pending")) { cancel(p.getUUID()); return; }
            String status = moved == need ? "done" : dir < 0 ? "full" : "stock";
            if (dir > 0 && moved < need) {
                int space = space(p,key,locks);
                if (space == 0) status = "space";
                else if ((flags & CRAFT) != 0 && !once) {
                    var owner = state.getUUID("uuid");
                    int amount = Math.min(space,need-moved);
                    if (StorageHelper.poweredExtraction(a.energy,a.storage,key,1,a.source,Actionable.SIMULATE) == 0
                            && a.node.getGrid().getStorageService().getCachedInventory().get(key) == 0) {
                        requested.add(owner);
                        status = RefillOrders.request(a,owner,key,amount);
                    }
                }
            }
            state.putString("status",status);
        }
        if (!once) {
            var previous = orders.put(p.getUUID(), requested);
            if (previous != null) for (var id : previous) if (!requested.contains(id)) RefillOrders.cancel(id);
        }
        if (a.profile.rules.contains("bulk") && !data.getBoolean("bulkHeld")) {
            var filter = bulk(a);
            for (int i = 9; i < 36; i++) {
                var stack = inv.getItem(i);
                if (stack.isEmpty() || protectedSlot(p,i,locks) || stack.getItem() instanceof WirelessTerminalItem
                        || stack.getItem() instanceof SmartFilterItem) continue;
                var k = AEItemKey.of(stack);
                if (exact.contains(k) || !a.visible.test(k) || !filter.matcher().test(k)) continue;
                put(a,i,k,stack.getCount());
                if (data.contains("pending")) return;
            }
        }
    }

    private static int space(ServerPlayer p, AEItemKey key, long locks) {
        int free = 0, max = Math.min(key.toStack().getMaxStackSize(),p.getInventory().getMaxStackSize());
        for (int i=0;i<36;i++) {
            if (protectedSlot(p,i,locks)) continue;
            var stack = p.getInventory().getItem(i);
            if (stack.isEmpty() || key.matches(stack)) free += Math.max(0,max-stack.getCount());
        }
        return free;
    }

    private static void retain(Access access, AEItemKey key, int amount) {
        var data=access.profile.state;
        data.put("pending",key.toTagGeneric(access.player().registryAccess()));
        data.putInt("pendingCount",amount);
    }

    private static int put(Access a, int slot, AEItemKey key, int amount) {
        var inv = a.player().getInventory();
        var stack = inv.getItem(slot);
        if (!key.matches(stack)) return 0;
        int accepted = (int) StorageHelper.poweredInsert(a.energy,a.storage,key,Math.min(stack.getCount(),amount),a.source,Actionable.SIMULATE);
        if (accepted == 0 || !key.matches(inv.getItem(slot))) return 0;
        var removed = inv.removeItem(slot,accepted);
        int moved = (int) StorageHelper.poweredInsert(a.energy,a.storage,key,removed.getCount(),a.source);
        removed.shrink(moved);
        if (!removed.isEmpty()) {
            var current=inv.getItem(slot);
            if (current.isEmpty()) { inv.setItem(slot,removed); return moved; }
            if (key.matches(current)) {
                int restore=Math.clamp(current.getMaxStackSize()-current.getCount(),0,removed.getCount());
                current.grow(restore);
                if (restore>0) inv.setChanged();
                removed.shrink(restore);
            }
            if (!removed.isEmpty()) retain(a,key,removed.getCount());
        }
        return moved;
    }

    private static int move(Access a, AEItemKey key, int need, long locks, boolean hotbar) {
        var p = a.player();
        int moved = 0;
        for (int pass=0;pass<(need>0?2:1);pass++) {
            for (int i=0; i<36 && moved != need; i++) {
                if (protectedSlot(p,i,locks)) continue;
                var stack = p.getInventory().getItem(i);
                if (need < 0) {
                    if ((i>=9 || hotbar) && key.matches(stack)) {
                        moved -= put(a,i,key,moved-need);
                        if (a.profile.state.contains("pending")) return moved;
                    }
                } else {
                    if (pass == 0 ? !key.matches(stack) : !stack.isEmpty()) continue;
                    int limit = Math.min(key.toStack().getMaxStackSize(),p.getInventory().getMaxStackSize());
                    int room = Math.min(need-moved, limit-stack.getCount());
                    if (room <= 0) continue;
                    int got = (int) StorageHelper.poweredExtraction(a.energy,a.storage,key,room,a.source);
                    if (got == 0) return moved;
                    var current = p.getInventory().getItem(i);
                    if (!protectedSlot(p,i,locks) && (current.isEmpty() || key.matches(current)) && current.getCount()+got<=limit) {
                        p.getInventory().setItem(i,key.toStack(current.getCount()+got));
                        moved += got;
                    } else {
                        int refund = (int) StorageHelper.poweredInsert(a.energy,a.storage,key,got,a.source);
                        if (refund < got) retain(a,key,got-refund);
                        return moved;
                    }
                }
            }
        }
        return moved;
    }

    /** One selected rule per response. Never sync a player's entire sample inventory. */
    public static String summary(Access a, int index) {
        return summary(a.profile, a, index);
    }

    public static String summary(SupplyProfile profile, @Nullable Access a, int index) {
        var data = profile.state;
        var rules = profile.rules;
        var list = profile.items();
        var out = new CompoundTag();
        for (var k : List.of("flags", "target", "low", "high", "locks"))
            if (rules.contains(k)) out.put(k, rules.get(k).copy());
        for (var k : List.of("revision", "hold", "last", "mb", "bulkHeld", "pendingCount", "short"))
            if (data.contains(k)) out.put(k, data.get(k).copy());
        out.putInt("index", index);
        out.putBoolean("online", a != null);
        var grant = grants.get(profile.player.getUUID());
        out.putBoolean("active", a != null ? active(a) : grant != null && grant.matches(profile));
        out.putBoolean("bulk", rules.contains("bulk"));
        out.putInt("size", list.size());
        if (a != null && (index < 0 || index == XP_PAGE)) {
            out.putLong("autoXp", data.getBoolean("hold") ? 0 : xpGoal(profile));
            var xp = LiquidExperience.key();
            out.putLong("network", a.visible.test(xp) ? StorageHelper.poweredExtraction(a.energy,a.storage,xp,
                    Integer.MAX_VALUE * 20L,a.source,Actionable.SIMULATE) : 0);
            out.putLong("deposit", a.visible.test(xp) && (a.player().experienceLevel>0 || a.player().experienceProgress>0) ? StorageHelper.poweredInsert(a.energy,a.storage,xp,
                    ExperienceBalance.points(a.player().experienceLevel,a.player().experienceProgress)*20,a.source,Actionable.SIMULATE) : 0);
        }
        if (index >= 0 && index < list.size()) {
            var row = list.getCompound(index);
            var state = profile.rowState(index);
            var key = key(profile.player, row);
            if (key != null) {
                out.putString("name",key.getId().toString());
                int count=profile.player.getInventory().items.stream().filter(key::matches).mapToInt(ItemStack::getCount).sum();
                out.putInt("count",count);
                int flags=row.getInt("flags");
                if (a != null && (flags & ENABLED)!=0 && !state.getBoolean("hold") && a.visible.test(key)) {
                    long locks=rules.getLong("locks");
                    int dir=direction(row,state,count);
                    if (dir>0) {
                        int need=Math.min(space(a.player(),key,locks),row.getInt("target")-count);
                        long take=need==0?0:StorageHelper.poweredExtraction(a.energy,a.storage,key,need,a.source,Actionable.SIMULATE);
                        out.putLong("take",take);
                        if ((flags & CRAFT)!=0 && !a.node.getGrid().getCraftingService().isRequesting(key))
                            out.putLong("order",Math.min(4096,need-take));
                    } else if (dir<0) {
                        int movable=0;
                        for (int i=(flags & HOTBAR)==0?9:0;i<36;i++) {
                            var stack=a.player().getInventory().getItem(i);
                            if (!protectedSlot(a.player(),i,locks) && key.matches(stack)) movable+=stack.getCount();
                        }
                        if (movable>0) out.putLong("give",StorageHelper.poweredInsert(a.energy,a.storage,key,
                                Math.min(movable,count-row.getInt("target")),a.source,Actionable.SIMULATE));
                    }
                }
            }
            var visible = new CompoundTag();
            for (var k : List.of("flags", "target", "low", "high")) visible.putInt(k, row.getInt(k));
            for (var k : List.of("status", "last", "hold"))
                if (state.contains(k)) visible.put(k, state.get(k).copy());
            out.put("rule",visible);
        }
        return out.toString();
    }
}
