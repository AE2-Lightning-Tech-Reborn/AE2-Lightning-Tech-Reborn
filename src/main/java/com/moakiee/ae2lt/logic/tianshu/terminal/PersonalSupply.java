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

/** Profiles live with the player, never on a loaned terminal. A live grant binds one physical source to one grid. */
@EventBusSubscriber(modid = "ae2lt")
public final class PersonalSupply {
    // 0..127 select item rules. The XP editor shares the personal supply menu subscription.
    public static final int XP_PAGE = 128;

    public record Access(ServerPlayer player, IGridNode node, MEStorage storage, IEnergySource energy,
                         IActionSource source, Predicate<AEKey> visible, String id, boolean wireless) {}
    public record Edit(String op, int slot, int low, int target, int high, int flags, int index, int version) {
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Edit> STREAM_CODEC =
                net.minecraft.network.codec.StreamCodec.of(
                (buf, value) -> {
                    buf.writeUtf(value.op());
                    buf.writeVarInt(value.slot());
                    buf.writeVarInt(value.low());
                    buf.writeVarInt(value.target());
                    buf.writeVarInt(value.high());
                    buf.writeVarInt(value.flags());
                    buf.writeVarInt(value.index());
                    buf.writeVarInt(value.version());
                }, buf -> new Edit(buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
    }
    private record Grant(String id, IGrid grid, boolean wireless) {}
    private record Bulk(String id, int epoch, com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules rules) {}
    private static final Map<UUID,Grant> grants = new HashMap<>();
    private static final Map<UUID,Set<UUID>> orders = new HashMap<>();
    private static final Map<UUID,Long> cooldown = new HashMap<>();
    private static final Map<UUID,Bulk> bulk = new HashMap<>();
    private static final String ROOT = "ae2lt:supply";
    private static final int IN = 1, OUT = 2, CRAFT = 4, HOTBAR = 8, ENABLED = 16;

    public static String source(TianshuCraftingTerminalHost host, ServerPlayer player) {
        if (host instanceof TianshuWirelessCraftingTermMenuHost wireless) {
            var stack = wireless.getItemStack();
            if (!stack.has(ModDataComponents.SUPPLY_ID.get())) {
                stack.set(ModDataComponents.SUPPLY_ID.get(), UUID.randomUUID());
                player.getInventory().setChanged();
            }
            return wirelessId(stack);
        }
        if (host instanceof TianshuCraftingTerminalPart part)
            return player.level().dimension().identifier() + "/" + part.getBlockEntity().getBlockPos().asLong() + "/" + part.getSide();
        return "";
    }

    private static String wirelessId(ItemStack stack) {
        if (!stack.has(ModDataComponents.SUPPLY_ID.get()) || !stack.has(AEComponents.WIRELESS_LINK_TARGET)) return "";
        if (!stack.is(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get()) && (!(stack.getItem() instanceof ItemWUT)
                || !WTDefinition.exists("tianshu_crafting") || !stack.has(WTDefinition.of("tianshu_crafting").componentType()))) return "";
        return stack.get(ModDataComponents.SUPPLY_ID.get()) + "/" + stack.get(AEComponents.WIRELESS_LINK_TARGET);
    }

    private static CompoundTag profile(Access a) {
        var data = a.player.getPersistentData();
        if (!data.contains(ROOT)) data.put(ROOT, new CompoundTag());
        var root = data.getCompoundOrEmpty(ROOT);
        if (!root.contains(a.id)) {
            var profile = new CompoundTag();
            profile.put("items", new ListTag());
            profile.putInt("low", 25); profile.putInt("target", 30); profile.putInt("high", 35);
            root.put(a.id, profile);
        }
        return root.getCompoundOrEmpty(a.id);
    }

    private static boolean active(Access a) {
        var grant = grants.get(a.player.getUUID());
        return grant != null && grant.grid == a.node.getGrid() && grant.id.equals(a.id);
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
        if (data.contains(ROOT)) event.getEntity().getPersistentData().put(ROOT, data.getCompoundOrEmpty(ROOT).copy());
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
        var saved = player.getPersistentData().getCompoundOrEmpty(ROOT).getCompoundOrEmpty(grant.id);
        if (!configured(saved)) { cancel(id); return; }
        if (!player.isAlive() || player.isSpectator() || !player.containerMenu.getCarried().isEmpty()
                || cooldown.getOrDefault(id,0L) > player.level().getGameTime()) { cancel(id); return; }
        Access access = null;
        if (player.containerMenu instanceof TianshuCraftingTermMenu menu) access = menu.supplyAccess();
        else if (grant.wireless && player.containerMenu == player.inventoryMenu) {
            for (var locator : TianshuWirelessIngredientSource.locate(player)) {
                if (!grant.id.equals(wirelessId(locator.locateItem(player)))) continue;
                var host = TianshuWirelessIngredientSource.open(player, locator);
                if (host == null || host.getInventory() == null || !host.getActionableNode().isActive()
                        || host.getActionableNode().getGrid() != grant.grid) break;
                var views = new ArrayList<ItemStack>();
                host.getViewCellStorage().forEach(views::add);
                var filter = ViewCellItem.createItemFilter(views);
                access = new Access(player, host.getActionableNode(), host.getInventory(), host, new PlayerSource(player, host),
                        key -> filter == null || filter.isListed(key), grant.id, true);
                break;
            }
        }
        if (access == null || !active(access)) { cancel(id); return; }
        var data = profile(access);
        long goal = xpGoal(player,data);
        if (goal == 0) data.remove("direction");
        if (data.getBooleanOr("hold", false)) {
            if (data.getLongOr("mb", 0L) > 0) {
                long balance = ExperienceBalance.points(player.experienceLevel,player.experienceProgress);
                ExperienceBalance.transfer(access,data,balance);
            }
        } else if (goal != 0 || data.getLongOr("mb", 0L) > 0) {
            long balance = ExperienceBalance.points(player.experienceLevel,player.experienceProgress);
            long moved = ExperienceBalance.transfer(access,data,balance+goal);
            data.putLong("last",moved);
            data.putInt("direction",Long.signum(goal-moved));
            data.putLong("short",Math.abs(goal-moved));
        }
        if (saved.contains("pending") || !saved.getListOrEmpty("items").isEmpty() || saved.contains("bulk")) run(access, data, false);
    }

    private static boolean configured(CompoundTag data) {
        if (data.contains("pending") || (data.getIntOr("flags", 0) & (IN | OUT)) != 0 || data.getLongOr("mb", 0L) > 0 || data.contains("bulk")) return true;
        for (var entry : data.getListOrEmpty("items")) {
            int flags=((CompoundTag)entry).getIntOr("flags", 0);
            if ((flags & ENABLED) != 0 && (flags & (IN | OUT)) != 0) return true;
        }
        return false;
    }

    private static long xpGoal(ServerPlayer player, CompoundTag data) {
        int flags=data.getIntOr("flags", 0), prior=data.getIntOr("direction", 0);
        long change=ExperienceBalance.start(data.getIntOr("target", 0))
                - ExperienceBalance.points(player.experienceLevel,player.experienceProgress);
        if (change > 0 && (flags & IN) != 0 && (prior > 0 || player.experienceLevel < data.getIntOr("low", 0))) return change;
        if (change < 0 && (flags & OUT) != 0 && (prior < 0 || player.experienceLevel >= data.getIntOr("high", 0))) return change;
        return 0;
    }

    public static void manual(Access a, AEItemKey key, int delta) {
        if (a == null || delta == 0 || key == null || !active(a)) return;
        var data=profile(a);
        for (var entry : data.getListOrEmpty("items")) {
            var row=(CompoundTag)entry;
            if (!key.equals(key(a.player,row))) continue;
            if ((row.getIntOr("flags", 0) & ENABLED) == 0) return;
            int count=a.player.getInventory().getNonEquipmentItems().stream().filter(key::matches).mapToInt(ItemStack::getCount).sum();
            if (key.matches(a.player.containerMenu.getCarried())) count+=a.player.containerMenu.getCarried().getCount();
            if (direction(row,count)*Integer.signum(delta)<0) {
                row.putBoolean("hold",true);
                row.putString("status","heldItem");
                cancel(a.player.getUUID());
            }
            return;
        }
        if (delta>0 && data.contains("bulk") && bulk(a,data).matcher().test(key)) data.putBoolean("bulkHeld",true);
    }

    private static com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules bulk(Access a, CompoundTag data) {
        var id=a.player.getUUID();
        var cached=bulk.get(id);
        if(cached==null || !cached.id.equals(a.id) || cached.epoch!=SmartFilterItem.epoch()) {
            cached=new Bulk(a.id,SmartFilterItem.epoch(),SmartFilterItem.compile(data.getCompoundOrEmpty("bulk"),a.player.registryAccess()));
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
        if (e == null || e.op == null || e.op.length() > 24 || e.flags < 0 || e.flags > 31) return;
        var p = a.player;
        var id = p.getUUID();
        var data = profile(a);
        var list = data.getListOrEmpty("items");
        if (e.version != data.getIntOr("revision", 0) && !e.op.equals("anvil")) return;
        switch (e.op) {
            case "enable" -> {
                cancel(id);
                grants.put(id, new Grant(a.id, a.node.getGrid(),a.wireless));
                pause(p);
            }
            case "pause" -> { grants.remove(id); cancel(id); }
            case "resume" -> data.remove("hold");
            case "xp" -> {
                if ((e.flags & ~(IN | OUT)) != 0 || !valid(e, ExperienceBalance.MAX_LEVEL, true)) return;
                settings(data,e); data.remove("hold"); data.remove("direction");
            }
            case "lock" -> {
                if (e.slot < 0 || e.slot >= 36) return;
                data.putLong("locks", data.getLongOr("locks", 0L) ^ 1L << e.slot);
                cancel(id);
            }
            case "drop" -> {
                if (e.index < 0 || e.index >= list.size()) return;
                list.remove(e.index);
                cancel(id);
            }
            case "bulkResume" -> data.remove("bulkHeld");
            case "clearBulk" -> { data.remove("bulk"); bulk.remove(id); }
            case "item" -> {
                if (!valid(e, 65536, false) || e.slot < -2 || e.slot >= 36 || (e.flags & CRAFT) != 0 && (e.flags & IN) == 0) return;
                ItemStack sample;
                if (e.slot == -2) {
                    if (!(p.containerMenu instanceof TianshuCraftingTermMenu menu)
                            || !(menu.sampleKey() instanceof AEItemKey selected)) return;
                    sample=selected.toStack();
                } else sample = e.slot == -1 ? p.containerMenu.getCarried() : p.getInventory().getItem(e.slot);
                if (sample.isEmpty() || sample.getItem() instanceof WirelessTerminalItem) return;
                if (sample.getItem() instanceof SmartFilterItem) {
                    var doc = SmartFilterItem.document(sample);
                    if (doc.getListOrEmpty("rules").isEmpty()
                            || SmartFilterItem.compile(doc, p.registryAccess()) == com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules.INVALID) return;
                    data.put("bulk",doc); data.remove("bulkHeld"); bulk.remove(id);
                } else {
                    var key = AEItemKey.of(sample);
                    CompoundTag row = null;
                    for (var t : list) if (key.equals(key(p, (CompoundTag)t))) row = (CompoundTag)t;
                    if (row == null) {
                        if (list.size() >= XP_PAGE) return;
                        row = new CompoundTag();
                        row.put("key", com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeKey(p.registryAccess(), key));
                        row.store("uuid",net.minecraft.core.UUIDUtil.CODEC,UUID.randomUUID());
                        list.add(row);
                    }
                    settings(row, e);
                    row.remove("direction"); row.remove("hold"); row.remove("status");
                }
                cancel(id);
            }
            case "toggle" -> {
                if (e.index < 0 || e.index >= list.size()) return;
                var row = list.getCompoundOrEmpty(e.index);
                if (row.getBooleanOr("hold", false)) { row.remove("hold"); row.remove("status"); }
                else row.putInt("flags", row.getIntOr("flags", 0) ^ ENABLED);
                cancel(id);
            }
            case "once" -> run(a,data,true);
            case "in1","in10","out1","out10","allIn","allOut","to","top","anvil" -> {
                if (e.flags != 0 && ExperienceBalance.levelDelta(e.op, e.flags) == 0) return;
                if (e.op.equals("anvil") && anvilCost <= 0) return;
                if ((e.op.equals("top") || e.op.equals("to")) && (e.target<0 || e.target>ExperienceBalance.MAX_LEVEL)) return;
                long before = ExperienceBalance.points(p.experienceLevel,p.experienceProgress);
                long goal = ExperienceBalance.target(p.experienceLevel, p.experienceProgress,
                        e.op.equals("anvil") ? "top" : e.op, e.op.equals("anvil") ? anvilCost : e.target, e.flags);
                long moved = ExperienceBalance.transfer(a,data,goal);
                data.putLong("last",moved);
                data.putLong("short",e.op.equals("allOut") ? 0 : Math.abs(goal-before-moved));
                data.remove("direction");
                if (Long.signum(moved)*Long.signum(xpGoal(p,data)) < 0) data.putBoolean("hold",true);
                pause(p);
            }
            default -> { return; }
        }
        data.putInt("revision", data.getIntOr("revision", 0)+1);
    }

    private static void settings(CompoundTag row, Edit edit) {
        row.putInt("low",edit.low); row.putInt("target",edit.target); row.putInt("high",edit.high); row.putInt("flags",edit.flags);
    }
    private static AEItemKey key(ServerPlayer p, CompoundTag row) {
        return com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.readKey(p.registryAccess(), row.getCompoundOrEmpty("key")) instanceof AEItemKey item ? item : null;
    }
    private static int direction(CompoundTag row, int count) {
        int flags = row.getIntOr("flags", 0), target = row.getIntOr("target", 0), prior = row.getIntOr("direction", 0);
        if ((flags & IN) != 0 && (count < row.getIntOr("low", 0) || prior > 0 && count < target)) return 1;
        if ((flags & OUT) != 0 && (count > row.getIntOr("high", 0) || prior < 0 && count > target)) return -1;
        return 0;
    }
    private static boolean protectedSlot(ServerPlayer p, int i, long locks) {
        return p.getInventory().getSelectedSlot() == i || (locks & 1L << i) != 0;
    }
    private static void run(Access a, CompoundTag data, boolean once) {
        var p = a.player;
        var inv = p.getInventory();
        long locks = data.getLongOr("locks", 0L);
        var list = data.getListOrEmpty("items");
        if (data.contains("pending")) {
            int count = data.getIntOr("pendingCount", 0);
            if (count <= 0 || !(com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.readKey(p.registryAccess(),data.getCompoundOrEmpty("pending")) instanceof AEItemKey item)) {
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
        for (var stack : inv.getNonEquipmentItems()) if (!stack.isEmpty()) counts.merge(AEItemKey.of(stack),stack.getCount(),Integer::sum);
        var exact = new HashSet<AEItemKey>();
        var requested = new HashSet<UUID>();
        for (var t : list) {
            var row = (CompoundTag)t;
            var key = key(p,row);
            if (key == null || !exact.add(key)) continue;
            int flags = row.getIntOr("flags", 0);
            if ((flags & ENABLED) == 0 || row.getBooleanOr("hold", false) || !a.visible.test(key)) continue;
            int count = counts.getOrDefault(key,0);
            int dir = direction(row,count);
            row.putInt("direction",dir);
            if (dir == 0) continue;
            int need = row.getIntOr("target", 0) - count;
            int moved = move(a,key,need,locks,(flags & HOTBAR) != 0);
            row.putInt("last", moved);
            if (data.contains("pending")) { cancel(p.getUUID()); return; }
            String status = moved == need ? "done" : dir < 0 ? "full" : "stock";
            if (dir > 0 && moved < need) {
                int space = space(p,key,locks);
                if (space == 0) status = "space";
                else if ((flags & CRAFT) != 0 && !once) {
                    var owner = row.read("uuid", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
                    int amount = Math.min(space,need-moved);
                    if (StorageHelper.poweredExtraction(a.energy,a.storage,key,1,a.source,Actionable.SIMULATE) == 0
                            && a.node.getGrid().getStorageService().getCachedInventory().get(key) == 0) {
                        requested.add(owner);
                        status = RefillOrders.request(a,owner,key,amount);
                    }
                }
            }
            row.putString("status",status);
        }
        if (!once) {
            var previous = orders.put(p.getUUID(), requested);
            if (previous != null) for (var id : previous) if (!requested.contains(id)) RefillOrders.cancel(id);
        }
        if (data.contains("bulk") && !data.getBooleanOr("bulkHeld", false)) {
            var filter = bulk(a,data);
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
        var data=profile(access);
        data.put("pending",com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeKey(access.player.registryAccess(), key));
        data.putInt("pendingCount",amount);
    }

    private static int put(Access a, int slot, AEItemKey key, int amount) {
        var inv = a.player.getInventory();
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
        var p = a.player;
        int moved = 0;
        for (int pass=0;pass<(need>0?2:1);pass++) {
            for (int i=0; i<36 && moved != need; i++) {
                if (protectedSlot(p,i,locks)) continue;
                var stack = p.getInventory().getItem(i);
                if (need < 0) {
                    if ((i>=9 || hotbar) && key.matches(stack)) {
                        moved -= put(a,i,key,moved-need);
                        if (profile(a).contains("pending")) return moved;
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
        var data = profile(a);
        var list = data.getListOrEmpty("items");
        var out = new CompoundTag();
        for (var k : List.of("flags","target","low","high","revision","locks","hold","last","mb","bulkHeld","pendingCount","short"))
            if (data.contains(k)) out.put(k,data.get(k).copy());
        out.putInt("index",index);
        out.putLong("autoXp",data.getBooleanOr("hold", false) ? 0 : xpGoal(a.player,data));
        out.putBoolean("active",active(a));
        out.putBoolean("bulk",data.contains("bulk"));
        out.putInt("size",list.size());
        var xp = LiquidExperience.key();
        out.putLong("network",a.visible.test(xp) ? StorageHelper.poweredExtraction(a.energy,a.storage,xp,
                Integer.MAX_VALUE * 20L,a.source,Actionable.SIMULATE) : 0);
        out.putLong("deposit",a.visible.test(xp) && (a.player.experienceLevel>0 || a.player.experienceProgress>0) ? StorageHelper.poweredInsert(a.energy,a.storage,xp,
                ExperienceBalance.points(a.player.experienceLevel,a.player.experienceProgress)*20,a.source,Actionable.SIMULATE) : 0);
        if (index >= 0 && index < list.size()) {
            var row = list.getCompoundOrEmpty(index);
            var key = key(a.player,row);
            if (key != null) {
                out.putString("name",key.getId().toString());
                int count=a.player.getInventory().getNonEquipmentItems().stream().filter(key::matches).mapToInt(ItemStack::getCount).sum();
                out.putInt("count",count);
                int flags=row.getIntOr("flags", 0);
                if ((flags & ENABLED)!=0 && !row.getBooleanOr("hold", false) && a.visible.test(key)) {
                    long locks=data.getLongOr("locks", 0L);
                    int dir=direction(row,count);
                    if (dir>0) {
                        int need=Math.min(space(a.player,key,locks),row.getIntOr("target", 0)-count);
                        long take=need==0?0:StorageHelper.poweredExtraction(a.energy,a.storage,key,need,a.source,Actionable.SIMULATE);
                        out.putLong("take",take);
                        if ((flags & CRAFT)!=0 && !a.node.getGrid().getCraftingService().isRequesting(key))
                            out.putLong("order",Math.min(4096,need-take));
                    } else if (dir<0) {
                        int movable=0;
                        for (int i=(flags & HOTBAR)==0?9:0;i<36;i++) {
                            var stack=a.player.getInventory().getItem(i);
                            if (!protectedSlot(a.player,i,locks) && key.matches(stack)) movable+=stack.getCount();
                        }
                        if (movable>0) out.putLong("give",StorageHelper.poweredInsert(a.energy,a.storage,key,
                                Math.min(movable,count-row.getIntOr("target", 0)),a.source,Actionable.SIMULATE));
                    }
                }
            }
            var visible = row.copy(); visible.remove("key"); visible.remove("uuid");
            out.put("rule",visible);
        }
        return out.toString();
    }
}
