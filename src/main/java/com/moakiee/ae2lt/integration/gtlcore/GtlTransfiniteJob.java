package com.moakiee.ae2lt.integration.gtlcore;

import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongMaps;
import net.minecraft.world.level.Level;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKeyType;
import appeng.core.AELog;
import appeng.crafting.CraftingLink;
import appeng.crafting.inv.ListCraftingInventory;

import com.moakiee.ae2lt.mixin.thunderbolt.accessor.ElapsedTimeTrackerAccessor;
import com.moakiee.thunderbolt.api.crafting.batch.BatchJobView;
import com.moakiee.thunderbolt.api.crafting.batch.BatchTaskHandle;

public record GtlTransfiniteJob(Level level, CraftingLink link, ListCraftingInventory waitingFor,
        Object2LongMap<IPatternDetails> tasks, ElapsedTimeTrackerAccessor tracker, Runnable markDirty)
        implements BatchJobView {

    private static final ClassValue<Access> ACCESS = new ClassValue<>() {
        @Override
        protected @Nullable Access computeValue(Class<?> owner) {
            try {
                var job = field(owner, "job");
                var type = job.getType();
                return new Access(job, field(type, "link"), field(type, "waitingFor"),
                        field(type, "tasks"), field(type, "timeTracker"));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unknownLayout) {
                return null;
            }
        }
    };

    @SuppressWarnings("unchecked")
    public static @Nullable GtlTransfiniteJob view(Object owner, Level level, Runnable markDirty) {
        var access = ACCESS.get(owner.getClass());
        if (access == null) return null;
        try {
            var job = access.job().get(owner);
            if (job == null) return null;
            return new GtlTransfiniteJob(level, (CraftingLink) access.link().get(job),
                    (ListCraftingInventory) access.waiting().get(job),
                    (Object2LongMap<IPatternDetails>) access.tasks().get(job),
                    (ElapsedTimeTrackerAccessor) access.tracker().get(job), markDirty);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unknownLayout) {
            return null;
        }
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Override
    public Iterator<BatchTaskHandle> taskIterator() {
        var entries = Object2LongMaps.fastIterator(tasks);
        return new Iterator<>() {
            @Override public boolean hasNext() { return entries.hasNext(); }
            @Override public void remove() { entries.remove(); }
            @Override public BatchTaskHandle next() { return new Task(entries.next()); }
        };
    }

    @Override
    public UUID craftingId() {
        return link.getCraftingID();
    }

    @Override
    public void addContainerMaxItems(long count, AEKeyType type) {
        tracker.ae2lt$addMaxItems(count, type);
    }

    @Override
    public void failDispatch(String reason, Throwable cause) {
        link.cancel();
        markDirty.run();
        AELog.warn("[ae2lt] Transfinite job canceled after dispatch failure: %s. %s", reason, cause);
    }

    private record Access(Field job, Field link, Field waiting, Field tasks, Field tracker) {
    }

    private record Task(Object2LongMap.Entry<IPatternDetails> entry) implements BatchTaskHandle {
        @Override public IPatternDetails details() { return entry.getKey(); }
        @Override public long getValue() { return entry.getLongValue(); }
        @Override public void setValue(long value) { entry.setValue(value); }
    }
}
