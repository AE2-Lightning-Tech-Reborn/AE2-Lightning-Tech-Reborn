package com.moakiee.ae2lt.logic;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.StorageHelper;
import appeng.util.SettingsFrom;
import com.moakiee.ae2lt.mixin.VacuumOrbAccess;
import com.moakiee.ae2lt.registry.*;
import net.minecraft.core.SectionPos;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;

/** One independent clock per lane, regardless of wireless endpoint count. */
public final class VacuumCollector {
    public static final int ITEMS = 1, EXPERIENCE = 2, REDSTONE = 3, SHOW = 4, RESET = 5;
    public static final int INSTALLED = 4096, ALLOWED = 8192;
    private static final int DISPLAY = 1 << 14, AREA_SHIFT = 15, ADJUST = 100;
    private int config = ITEMS | EXPERIENCE;
    private VacuumArea area = VacuumArea.DEFAULT;
    private long pending;
    private final Lane items = new Lane(), experience = new Lane();
    private static final class Lane {
        int section, index, idle;
        long due, cursorSection;
        // One round examines at most 32 entries and snapshots eight candidates before
        // any insertion callback can mutate the live list. Only integer cursors survive.
        final Entity[] candidates = new Entity[8];
        final long[] sections = new long[8];

        int collect(ServerLevel level, AABB bounds, boolean xp) {
            int minX = SectionPos.blockToSectionCoord((int)bounds.minX);
            int minY = SectionPos.blockToSectionCoord((int)bounds.minY);
            int minZ = SectionPos.blockToSectionCoord((int)bounds.minZ);
            int sx = SectionPos.blockToSectionCoord((int)bounds.maxX-1)-minX+1;
            int sy = SectionPos.blockToSectionCoord((int)bounds.maxY-1)-minY+1;
            int sz = SectionPos.blockToSectionCoord((int)bounds.maxZ-1)-minZ+1;
            int total = sx*sy*sz;
            int count = 0, budget = 32;
            for (int visited = 0; visited < total; visited++) {
                section %= total;
                long key = SectionPos.asLong(minX+section%sx, minY+section/(sx*sz), minZ+section/sx%sz);
                cursorSection = key;
                var current = level.entityManager.sectionStorage.getSection(key);
                if (current != null && current.getStatus().isAccessible()) {
                    var entities = current.storage.allInstances;
                    while (index < entities.size()) {
                        var entity = entities.get(index++);
                        if ((xp ? entity instanceof ExperienceOrb : entity instanceof ItemEntity)
                                && entity.isAlive() && bounds.contains(entity.position())) {
                            sections[count] = key;
                            candidates[count++] = entity;
                        }
                        if (--budget == 0 || count == candidates.length) return count;
                    }
                }
                section = (section+1)%total;
                index = 0;
            }
            return count;
        }
    }
    public long status(boolean installed, boolean allowed) {
        return config | (installed ? INSTALLED : 0) | (allowed ? ALLOWED : 0) | (area.pack() << AREA_SHIFT);
    }

    public static VacuumArea area(long state) { return VacuumArea.unpack(state >>> AREA_SHIFT); }
    public static boolean showing(long state) { return (state & DISPLAY) != 0; }
    public static int redstone(long state) { return (int)(state >> 10) & 3; }

    // Send a relative step, not a client snapshot. Multiple clicks may arrive before the next GUI sync.
    public static int step(int field, int delta) {
        if (field < 0 || field >= VacuumArea.VALUES || delta == 0 || Math.abs((long)delta) > 5)
            throw new IllegalArgumentException("Invalid vacuum step");
        return ADJUST + field*11 + delta+5;
    }

    public boolean action(int command) {
        var before = area;
        switch (command) {
            case ITEMS, EXPERIENCE -> config ^= command;
            case REDSTONE -> config = (config & ~(3 << 10)) | ((redstone(config)+1)%3 << 10);
            case SHOW -> config ^= DISPLAY;
            case RESET -> area = VacuumArea.DEFAULT;
            default -> {
                if (command < ADJUST || command >= ADJUST + VacuumArea.VALUES*11) return false;
                int code = command-ADJUST;
                area = area.adjust(code/11,code%11-5);
                if (area.equals(before)) return false;
            }
        }
        if (command != SHOW) wake(!area.equals(before));
        return true;
    }

    public void wake() { wake(false); }

    private void wake(boolean moved) {
        items.due = experience.due = 0;
        items.idle = experience.idle = 0;
        if (moved) items.index = items.section = experience.index = experience.section = 0;
    }

    /** Legacy saves used two symmetric radii in the low twelve bits. */
    public void configure(int value) {
        int h = value >> 2 & 15, v = value >> 6 & 15;
        if (value < 0 || value > 4095 || h > 12 || v > 8 || redstone(value) > 2) return;
        var next = new VacuumArea(2*h+1,2*v+1,2*h+1,0,0,0);
        config = value & (3 | 3 << 10);
        wake(!area.equals(next));
        area = next;
    }

    public void saveSettings(CompoundTag tag) {
        tag.putLong("vacuum", status(false,false));
    }

    public void loadSettings(CompoundTag tag) {
        if (tag.get("vacuum") instanceof net.minecraft.nbt.IntTag) {
            configure(tag.getIntOr("vacuum", 0));
        } else if (tag.get("vacuum") instanceof net.minecraft.nbt.LongTag) {
            long state = tag.getLongOr("vacuum", 0L);
            if (state >>> (AREA_SHIFT+VacuumArea.BITS) != 0 || redstone(state) > 2) return;
            VacuumArea next;
            try { next = area(state); }
            catch (IllegalArgumentException invalid) { return; }
            config = (int)state & (3 | 3 << 10 | DISPLAY);
            wake(!area.equals(next));
            area = next;
        }
    }

    // An opt-in block-entity update keeps the world overlay alive after the menu closes.
    public void writeOverlay(net.minecraft.network.RegistryFriendlyByteBuf data) {
        data.writeBoolean(showing(config));
        if (showing(config)) data.writeLong(area.pack());
    }

    public static void readOverlay(net.minecraft.network.RegistryFriendlyByteBuf data,
                                   net.minecraft.world.level.block.entity.BlockEntity owner) {
        var area = data.readBoolean() ? VacuumArea.unpack(data.readLong()) : null;
        if (owner.getLevel() != null && owner.getLevel().isClientSide())
            com.moakiee.ae2lt.client.render.NetworkDeviceHighlight.vacuum(owner,area);
    }

    public void save(CompoundTag tag) {
        saveSettings(tag);
        if (pending > 0) tag.putLong("vacuumRemainder", pending);
    }

    public void load(CompoundTag tag) {
        loadSettings(tag);
        pending = Math.max(0, tag.getLongOr("vacuumRemainder", 0L));
    }

    public void exportSettings(SettingsFrom mode, DataComponentMap.Builder builder) {
        if (mode == SettingsFrom.DISMANTLE_ITEM && (pending > 0 || config != 3 || !area.equals(VacuumArea.DEFAULT))) {
            var data = new CompoundTag();
            save(data);
            builder.set(ModDataComponents.VACUUM_BUFFER.get(), CustomData.of(data));
        }
    }
    public void importSettings(SettingsFrom mode, DataComponentMap map) {
        var data = map.get(ModDataComponents.VACUUM_BUFFER.get());
        if (mode == SettingsFrom.DISMANTLE_ITEM && data != null) load(data.copyTag());
    }
    public boolean hasPending() { return pending > 0; }

    public void tick(ServerLevel level, BlockPos pos, boolean installed, IGrid grid, IActionSource source,
                     Predicate<AEKey> accepts, Consumer<GenericStack> receipt, Runnable save) {
        if (grid == null || !grid.getEnergyService().isNetworkPowered()) return;
        long now = level.getGameTime();
        if (pending > 0 && now >= experience.due) {
            var key = LiquidExperience.key();
            long moved = StorageHelper.poweredInsert(grid.getEnergyService(), grid.getStorageService().getInventory(),
                    key, pending, source);
            if (moved > 0) {
                pending -= moved;
                save.run();
                receipt.accept(new GenericStack(key, moved));
            }
            experience.due = now + 5;
        }
        if (!installed || (config & 3) == 0 || redstone(config) != 0
                && level.hasNeighborSignal(pos) != (redstone(config) == 1)) return;
        if ((config & 1) != 0 && now >= items.due)
            scan(items, level, pos, grid, source, accepts, receipt, save);
        if ((config & 2) != 0 && pending == 0 && now >= experience.due)
            scan(experience, level, pos, grid, source, accepts, receipt, save);
    }

    private void scan(Lane lane, ServerLevel level, BlockPos pos, IGrid grid, IActionSource source,
                      Predicate<AEKey> accepts, Consumer<GenericStack> receipt, Runnable save) {
        boolean xp = lane == experience;
        var bounds = area.bounds(pos);
        int found = lane.collect(level,bounds,xp);
        boolean active = false;
        int removedInCursor = 0;
        var storage = grid.getStorageService().getInventory();
        var energy = grid.getEnergyService();
        for (int i=0; i<found; i++) {
            var entity = lane.candidates[i];
            long entitySection = lane.sections[i];
            lane.candidates[i] = null;
            if (xp && pending > 0) continue;
            if (!entity.isAlive() || !bounds.contains(entity.position()) || !level.hasChunkAt(entity.blockPosition())) continue;
            AEKey key;
            long amount;
            if (entity instanceof ItemEntity drop) {
                if (drop.hasPickUpDelay() || drop.getTarget() != null || drop.getItem().isEmpty()) continue;
                key = AEItemKey.of(drop.getItem());
                amount = drop.getItem().getCount();
            } else if (entity instanceof ExperienceOrb orb && orb.getValue() > 0
                    && ((VacuumOrbAccess) orb).ae2lt$count() > 0 && !orb.getPersistentData().contains("ae2ltpp:experience_conversion")) {
                key = LiquidExperience.key();
                amount = (long) orb.getValue() * LiquidExperience.MB;
            } else continue;
            if (!accepts.test(key)) continue;
            if (xp && StorageHelper.poweredInsert(energy, storage, key, amount, source, Actionable.SIMULATE) < amount) continue;
            if (!entity.isAlive() || entity.level()!=level || !bounds.contains(entity.position())) continue;
            if (entity instanceof ExperienceOrb orb && (orb.getPersistentData().contains("ae2ltpp:experience_conversion")
                    || ((VacuumOrbAccess)orb).ae2lt$count()<=0 || (long)orb.getValue()*LiquidExperience.MB!=amount)) continue;
            if (entity instanceof ItemEntity drop && (drop.hasPickUpDelay() || drop.getTarget()!=null
                    || !(key instanceof AEItemKey item) || !item.matches(drop.getItem()) || drop.getItem().getCount()!=amount)) continue;
            long moved = Math.min(amount, StorageHelper.poweredInsert(energy, storage, key, amount, source));
            if (moved <= 0) continue;
            boolean discarded = false;
            if (entity instanceof ItemEntity drop) {
                var rest = drop.getItem().copyWithCount((int) (amount - moved));
                if (rest.isEmpty()) { drop.discard(); discarded = true; } else drop.setItem(rest);
            } else {
                var merged = (VacuumOrbAccess) entity;
                merged.ae2lt$count(merged.ae2lt$count() - 1);
                if (merged.ae2lt$count() == 0) { entity.discard(); discarded = true; }
                pending = amount - moved;
                if (pending > 0) save.run();
            }
            if (discarded && entitySection == lane.cursorSection) removedInCursor++;
            receipt.accept(new GenericStack(key, moved));
            active = true;
        }
        if (lane.index > 0 && removedInCursor > 0) lane.index = Math.max(0, lane.index - removedInCursor);
        lane.idle = active || found > 0 ? 0 : Math.min(4, lane.idle + 1);
        lane.due = level.getGameTime() + (2 << lane.idle);
    }
}
