package com.moakiee.ae2lt.arc.recipe;

import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import com.moakiee.ae2lt.arc.network.ArcCatalogPacket;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Immutable index of effective arc recipes for one recipe-manager generation.
 * Automatically refreshes when a RecipeManager's recipe collection changes (e.g. /reload),
 * and isolates ServerLevel vs ClientLevel RecipeManagers cleanly via WeakHashMap so
 * singleplayer integrated servers never thrash the cache.
 */
public final class ArcRecipeIndex {
    private static final Logger LOG = LoggerFactory.getLogger(ArcRecipeIndex.class);

    private record CacheEntry(Object source, Snapshot snapshot) {
    }

    private static final Object LOCK = new Object();
    private static final Map<RecipeManager, CacheEntry> CACHE = new WeakHashMap<>();

    public record Snapshot(
            Map<Block, ArcProcessingRecipe> byInputBlock,
            List<ArcProcessingRecipe> all,
            List<LargeFactoryRecipeDefinition> orders
    ) {
        static final Snapshot EMPTY = new Snapshot(Map.of(), List.of(), List.of());
    }

    private static ArcCatalogPacket.Transfer incoming;
    private static volatile Snapshot client = Snapshot.EMPTY;

    public static void receive(ArcCatalogPacket packet) {
        if (packet.first()) disconnect();
        var transfer = packet.first() ? new ArcCatalogPacket.Transfer() : incoming;
        if (transfer == null) return;
        incoming = null;
        transfer.append(packet);
        if (packet.last()) client = assemble(transfer.decode());
        else incoming = transfer;
    }

    public static void disconnect() {
        client = Snapshot.EMPTY;
        incoming = null;
    }

    public static Snapshot display() {
        return client;
    }

    private ArcRecipeIndex() {
    }

    public static Snapshot get(Level level) {
        return level instanceof net.minecraft.server.level.ServerLevel server ? get(server.recipeAccess()) : client;
    }

    public static Snapshot get(RecipeManager manager) {
        synchronized (LOCK) {
            var source = manager.recipeMap();
            CacheEntry entry = CACHE.get(manager);
            if (entry != null && entry.source() == source) {
                return entry.snapshot();
            }
            Snapshot rebuilt = buildSnapshot(List.copyOf(manager.recipeMap().byType(ModRecipeTypes.ARC_PROCESSING_TYPE.get())));
            CACHE.put(manager, new CacheEntry(source, rebuilt));
            return rebuilt;
        }
    }

    public static void invalidate() {
        synchronized (LOCK) {
            CACHE.clear();
        }
    }

    private static Snapshot buildSnapshot(List<RecipeHolder<ArcProcessingRecipe>> holders) {
        var entries = new ArrayList<>(holders.stream().map(h -> new ArcCatalog.Entry(h.id().identifier(), h.value().program())).toList());
        entries.addAll(ArcScripts.definitions());
        var valid = ArcCatalog.resolve(entries, BuiltInRegistries.BLOCK::containsKey, BuiltInRegistries.ITEM::containsKey,
                ArcScripts::hasTick, ArcScripts::hasCommit, LOG::error);
        return publish(valid);
    }

    public static Snapshot publish(List<ArcCatalog.Entry> valid) {
        return assemble(valid.stream().map(entry -> new ArcProcessingRecipe(entry.id(), entry.program(),
                ArcFactoryOrders.resolve(entry.id(), entry.program()))).toList());
    }

    private static Snapshot assemble(List<ArcProcessingRecipe> recipes) {
        Map<Block, ArcProcessingRecipe> inputs = new IdentityHashMap<>();
        List<LargeFactoryRecipeDefinition> orders = new ArrayList<>();
        for (var recipe : recipes) {
            if (inputs.put(recipe.resolveInputBlock(), recipe) != null) {
                throw new IllegalArgumentException("Duplicate arc input " + recipe.program().input());
            }
            orders.addAll(ArcFactoryOrders.compile(recipe.id(), recipe.factory().orders()));
        }
        return new Snapshot(Map.copyOf(inputs), List.copyOf(recipes), List.copyOf(orders));
    }
}
