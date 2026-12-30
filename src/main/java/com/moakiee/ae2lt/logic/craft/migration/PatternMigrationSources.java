package com.moakiee.ae2lt.logic.craft.migration;

import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGridNode;
import appeng.blockentity.crafting.IMolecularAssemblerSupportedPattern;
import appeng.blockentity.crafting.MolecularAssemblerBlockEntity;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.util.inv.AppEngInternalInventory;
import com.moakiee.ae2lt.blockentity.MatrixPatternStorageBlockEntity;
import com.moakiee.ae2lt.blockentity.MatrixPortBlockEntity;
import com.moakiee.ae2lt.mixin.PatternProviderLogicAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Explicit optional APIs take precedence over the terminal-view fallback. No optional type is linked here. */
final class PatternMigrationSources {
    static final String EAE_PATTERN = "com.glodblock.github.extendedae.common.tileentities.matrix.TileAssemblerMatrixPattern";
    static final String EAEP_MATRIX = "com.extendedae_plus.content.matrix.supermatrix.SuperAssemblerMatrixBlockEntity";
    static final String EAEP_CORE = "com.extendedae_plus.content.matrix.PatternCorePlusBlockEntity";
    static final String ECO_BUS = "cn.dancingsnow.neoecoae.blocks.entity.crafting.ECOCraftingPatternBusBlockEntity";
    private static final String COMPACT_F9 = "com.sorrowmist.useless.compat.neoecoae.compact.entity.CompactF9BlockEntity";
    private static final String COMPACT_EXPOSED_BUS = "com.sorrowmist.useless.compat.neoecoae.compact.exposed.ExposedPatternBusBlockEntity";
    static final String EAE_ASSEMBLER = "com.glodblock.github.extendedae.common.tileentities.TileExMolecularAssembler";
    static final String DISK_BATCH_ASSEMBLER = "io.github.lounode.ae2pattern.common.block.entity.BatchAssemblerBlockEntity";
    private final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());

    static int priority(Class<?> type) {
        if (MigrationReflection.isType(type, COMPACT_EXPOSED_BUS)) return -1;
        if (MigrationReflection.isType(type, EAE_PATTERN) || MigrationReflection.isType(type, EAEP_MATRIX)
                || MigrationReflection.isType(type, ECO_BUS) || MigrationReflection.isType(type, COMPACT_F9)) return 0;
        if (MatrixPatternStorageBlockEntity.class.isAssignableFrom(type)
                || MolecularAssemblerBlockEntity.class.isAssignableFrom(type)
                || MigrationReflection.isType(type, DISK_BATCH_ASSEMBLER)) return 1;
        if (PatternProviderLogicHost.class.isAssignableFrom(type)) return 2;
        if (PatternContainer.class.isAssignableFrom(type)) return 3;
        return -1;
    }

    /** Activity-only pass: no pattern catalog, inventory view or decoding is needed to certify idle. */
    static BooleanSupplier executionProbe(Object owner) {
        Class<?> type = owner.getClass();
        if (MigrationReflection.isType(type, DISK_BATCH_ASSEMBLER)) {
            // isBusy() means intake capacity here, not whether buffered jobs or outputs still exist.
            return () -> Boolean.TRUE.equals(MigrationReflection.call(owner, "hasBufferedWork"))
                    || Boolean.TRUE.equals(MigrationReflection.call(MigrationReflection.field(owner, "cellBuffer"), "hasContents"))
                    || !Boolean.TRUE.equals(MigrationReflection.call(MigrationReflection.field(owner, "returns"), "isEmpty"));
        }
        if (MigrationReflection.isType(type, EAEP_MATRIX)) {
            Object cluster = MigrationReflection.call(owner, "eap$getSuperMatrixCluster");
            return cluster == null ? null : () -> MigrationReflection.call(owner, "eap$getSuperMatrixCluster") == cluster
                    && Boolean.TRUE.equals(MigrationReflection.call(cluster, "hasPendingWork"));
        }
        if (MigrationReflection.isType(type, EAE_PATTERN)) {
            Object superCluster = MigrationReflection.isType(type, EAEP_CORE)
                    ? MigrationReflection.call(owner, "eap$getSuperMatrixCluster") : null;
            Object cluster = superCluster != null ? superCluster : MigrationReflection.call(owner, "getCluster");
            return cluster == null ? null : superCluster != null
                    ? () -> MigrationReflection.call(owner, "eap$getSuperMatrixCluster") == cluster
                            && Boolean.TRUE.equals(MigrationReflection.call(cluster, "hasPendingWork"))
                    : () -> MigrationReflection.call(owner, "getCluster") == cluster && eaeBusy(cluster);
        }
        if (MigrationReflection.isType(type, COMPACT_F9)) {
            return () -> {
                Object network = MigrationReflection.call(owner, "compactNetworkCluster");
                return network != null && ecoBusy(network);
            };
        }
        if (MigrationReflection.isType(type, ECO_BUS)) {
            Object controller = MigrationReflection.call(owner, "getCraftingController");
            return controller == null ? null : () -> MigrationReflection.call(owner, "getCraftingController") == controller
                    && ecoBusy(controller);
        }
        if (MigrationReflection.isType(type, EAE_ASSEMBLER)) return () -> eaeCrafterBusy(owner);
        if (owner instanceof MatrixPatternStorageBlockEntity storage) {
            var pos = storage.getControllerPos();
            var level = storage.getLevel();
            if (pos == null || level == null || !level.isLoaded(pos)
                    || !(level.getBlockEntity(pos) instanceof com.moakiee.ae2lt.blockentity.MatrixControllerBlockEntity matrix)) return null;
            return matrix::hasPendingMigrationWork;
        }
        if (owner instanceof MolecularAssemblerBlockEntity assembler) {
            return () -> {
                var inventory = assembler.getInternalInventory();
                for (int slot = 0; slot < 10; slot++) if (!inventory.getStackInSlot(slot).isEmpty()) return true;
                return assembler.getCraftingProgress() > 0;
            };
        }
        if (owner instanceof PatternProviderLogicHost host) {
            return () -> host.getLogic().isBusy() || !host.getLogic().getReturnInv().isEmpty();
        }
        return null;
    }

    List<PatternMigrationSource> discover(IGridNode node, MatrixPortBlockEntity target) {
        Object owner = node.getOwner();
        if (owner == target || owner instanceof MatrixPatternStorageBlockEntity storage
                && storage.getLevel() == target.getLevel()
                && java.util.Objects.equals(storage.getControllerPos(), target.getControllerPos())) return List.of();
        var be = PatternMigrationSource.blockEntity(owner);
        if (be == null || be.getLevel() == null) return List.of();
        Class<?> type = owner.getClass();
        if (MigrationReflection.isType(type, COMPACT_EXPOSED_BUS)) return List.of();

        if (MigrationReflection.isType(type, EAEP_MATRIX)) {
            Object cluster = MigrationReflection.call(owner, "eap$getSuperMatrixCluster");
            if (cluster == null) return List.of();
            var result = new ArrayList<PatternMigrationSource>();
            for (Object entry : (List<?>) MigrationReflection.call(cluster, "getPatternInventorySources")) {
                Object host = MigrationReflection.call(entry, "host");
                addEaePattern(host, node, result);
            }
            return result;
        }
        if (MigrationReflection.isType(type, EAE_PATTERN)) {
            var result = new ArrayList<PatternMigrationSource>();
            addEaePattern(owner, node, result);
            return result;
        }
        if (!seen.add(owner)) return List.of();

        if (MigrationReflection.isType(type, DISK_BATCH_ASSEMBLER)) {
            var disks = (InternalInventory) MigrationReflection.call(owner, "getDiskInventory");
            var physical = source(owner, node, disks,
                    () -> (InternalInventory) MigrationReflection.call(owner, "getDiskInventory"),
                    executionProbe(owner), 1, 0, disks.size(), false, () -> {}, () -> {});
            var result = new ArrayList<PatternMigrationSource>();
            addDisks(physical, disks, physical.currentInventory, result);
            return result;
        }

        if (MigrationReflection.isType(type, COMPACT_F9)) {
            Object network = MigrationReflection.call(owner, "compactNetworkCluster");
            Object exposedBus = MigrationReflection.call(owner, "getExposedPatternBus");
            if (network == null || exposedBus == null) return List.of();
            Object provider = MigrationReflection.call(owner, "compactPatternProvider");
            BooleanSupplier attached = () -> MigrationReflection.call(owner, "getExposedPatternBus") == exposedBus
                    && MigrationReflection.call(owner, "compactNetworkCluster") == network;
            BooleanSupplier busy = () -> !attached.getAsBoolean() || ecoBusy(network);
            var result = new ArrayList<PatternMigrationSource>();
            for (var bus : (List<?>) MigrationReflection.call(provider, "buses"))
                addEcoBus(owner, node, bus, attached, busy, result);
            return result;
        }
        if (MigrationReflection.isType(type, ECO_BUS)) {
            Object originalController = MigrationReflection.call(owner, "getCraftingController");
            if (originalController == null) return List.of();
            var result = new ArrayList<PatternMigrationSource>();
            BooleanSupplier attached = () -> MigrationReflection.call(owner, "getCraftingController") == originalController;
            addEcoBus(owner, node, owner, attached, () -> !attached.getAsBoolean() || ecoBusy(originalController), result);
            return result;
        }
        if (owner instanceof MatrixPatternStorageBlockEntity storage) {
            var inventory = storage.getTerminalPatternInventory();
            return List.of(source(owner, node, inventory, storage::getTerminalPatternInventory,
                    () -> {
                        var pos = storage.getControllerPos();
                        if (pos == null || !storage.getLevel().isLoaded(pos)) return true;
                        var controller = storage.getLevel().getBlockEntity(pos);
                        return !(controller instanceof com.moakiee.ae2lt.blockentity.MatrixControllerBlockEntity matrix)
                                || matrix.hasPendingMigrationWork();
                    }, 1, 0, inventory.size(), false, storage::beginPatternBatch, storage::endPatternBatch));
        }
        if (owner instanceof MolecularAssemblerBlockEntity assembler) {
            var inventory = assembler.getInternalInventory();
            if (inventory.size() != 11) throw new IllegalStateException("Unsupported assembler slot layout");
            return List.of(source(owner, node, inventory, assembler::getInternalInventory,
                    () -> {
                        for (int slot = 0; slot < 10; slot++) if (!inventory.getStackInSlot(slot).isEmpty()) return true;
                        return assembler.getCraftingProgress() > 0;
                    }, 1, 10, 1, false, () -> {}, () -> {}));
        }
        if (owner instanceof PatternProviderLogicHost host) {
            var logic = host.getLogic();
            // Disk providers keep a derived pattern mirror in getPatternInv(). Never extract that copy.
            if (PatternMigrationDiskInventory.isDiskHost(owner)) {
                var disks = (InternalInventory) MigrationReflection.call(owner, "getDiskInventory");
                var result = new ArrayList<PatternMigrationSource>();
                var physical = source(owner, node, disks,
                        () -> (InternalInventory) MigrationReflection.call(owner, "getDiskInventory"),
                        () -> host.getLogic().isBusy() || !host.getLogic().getReturnInv().isEmpty(),
                        2, 0, disks.size(), false, () -> {}, () -> {});
                addDisks(physical, disks, physical.currentInventory, result);
                return result;
            }
            var inventory = logic.getPatternInv();
            var cached = ((PatternProviderLogicAccessor) logic).getPatterns();
            boolean hint = cached.stream().limit(32).anyMatch(pattern -> pattern instanceof IMolecularAssemblerSupportedPattern);
            return List.of(source(owner, node, inventory, () -> host.getLogic().getPatternInv(),
                    () -> host.getLogic().isBusy() || !host.getLogic().getReturnInv().isEmpty(),
                    2, 0, inventory.size(), hint, () -> {}, () -> {}));
        }
        if (owner instanceof PatternContainer container) {
            var inventory = container.getTerminalPatternInventory();
            // Subclasses and custom views can synthesize recipe rows, even when extraction simulates successfully.
            if (inventory.getClass() != AppEngInternalInventory.class) {
                throw new IllegalStateException("No certified physical inventory adapter");
            }
            if (node.getService(appeng.api.networking.crafting.ICraftingProvider.class) != null
                    || owner instanceof appeng.api.networking.crafting.ICraftingProvider) {
                throw new IllegalStateException("No certified execution-state adapter");
            }
            return List.of(source(owner, node, inventory, container::getTerminalPatternInventory,
                    () -> false, 3, 0, inventory.size(), false, () -> {}, () -> {}));
        }
        return List.of();
    }

    private static void addEcoBus(Object owner, IGridNode node, Object bus, BooleanSupplier attached,
            BooleanSupplier busy, List<PatternMigrationSource> result) {
        var inventory = (InternalInventory) MigrationReflection.call(bus, "getPatternSlotInventory");
        var physical = source(owner, node, inventory,
                () -> attached.getAsBoolean() ? (InternalInventory) MigrationReflection.call(bus, "getPatternSlotInventory") : null,
                busy, 0, 0, inventory.size(), false,
                () -> MigrationReflection.call(bus, "beginPatternBatch"),
                () -> MigrationReflection.call(bus, "endPatternBatch"));
        result.add(physical);
        addDisks(physical, inventory, physical.currentInventory, result);
    }

    private static boolean ecoBusy(Object controller) {
        return ((Number) MigrationReflection.call(controller, "getRunningThreadCount")).longValue() > 0;
    }

    private static void addDisks(PatternMigrationSource physical, InternalInventory disks,
            Supplier<InternalInventory> current, List<PatternMigrationSource> result) {
        var recipes = PatternMigrationDiskInventory.create(physical.owner, disks, physical.anchor::getGrid);
        if (recipes == null || recipes.size() == 0) return;
        result.add(source(physical.owner, physical.anchor, recipes,
                () -> current.get() == disks ? recipes : null, physical.busy,
                physical.priority, 0, recipes.size(), false, physical.beginBatch, physical.endBatch));
    }

    private void addEaePattern(Object owner, IGridNode anchor, List<PatternMigrationSource> result) {
        if (seen.contains(owner)) return;
        var inventory = (InternalInventory) MigrationReflection.call(owner, "getPatternInventory");
        Object superCluster = MigrationReflection.isType(owner.getClass(), EAEP_CORE)
                ? MigrationReflection.call(owner, "eap$getSuperMatrixCluster") : null;
        int limit = inventory.size();
        BooleanSupplier busy;
        if (superCluster != null) {
            limit = 0;
            for (Object entry : (List<?>) MigrationReflection.call(superCluster, "getPatternInventorySources")) {
                if (MigrationReflection.call(entry, "host") == owner) {
                    limit += ((InternalInventory) MigrationReflection.call(entry, "inventory")).size();
                }
            }
            busy = () -> Boolean.TRUE.equals(MigrationReflection.call(superCluster, "hasPendingWork"));
        } else {
            Object cluster = MigrationReflection.call(owner, "getCluster");
            busy = () -> cluster == null || eaeBusy(cluster);
        }
        busy.getAsBoolean(); // Validate the optional activity API before accepting this source.
        seen.add(owner);
        Object originalCluster = superCluster != null ? superCluster : MigrationReflection.call(owner, "getCluster");
        if (originalCluster == null) return;
        boolean hint = false;
        if (MigrationReflection.hasField(owner, "patterns")) {
            var cached = (List<?>) MigrationReflection.field(owner, "patterns");
            hint = cached.stream().limit(32).anyMatch(pattern -> pattern instanceof IMolecularAssemblerSupportedPattern);
        }
        result.add(source(owner, anchor, inventory,
                () -> {
                    Object now = superCluster != null ? MigrationReflection.call(owner, "eap$getSuperMatrixCluster")
                            : MigrationReflection.call(owner, "getCluster");
                    return now == originalCluster ? (InternalInventory) MigrationReflection.call(owner, "getPatternInventory") : null;
                },
                busy, 0, 0, Math.min(limit, inventory.size()), hint, () -> {}, () -> {}));
    }

    private static boolean eaeBusy(Object cluster) {
        if (((Number) MigrationReflection.call(cluster, "getBusyCrafterAmount")).intValue() > 0) return true;
        // EAE only marks a crafter full when its output buffer exceeds a threshold. Even one pending
        // output must prevent migration. These sets already exist; no pattern inventory is decoded here.
        for (String name : List.of("availableCrafters", "busyCrafters")) {
            for (Object crafter : (Iterable<?>) MigrationReflection.field(cluster, name)) {
                if (eaeCrafterBusy(crafter)) return true;
            }
        }
        return false;
    }

    static boolean eaeCrafterBusy(Object crafter) {
        if (((Number) MigrationReflection.field(crafter, "states")).intValue() != 0) return true;
        // Older EAE keeps undelivered outputs in the thread inventory; newer versions add a buffer.
        var inventory = (InternalInventory) MigrationReflection.field(crafter, "internalInv");
        for (int slot = 0; slot < inventory.size(); slot++) if (!inventory.getStackInSlot(slot).isEmpty()) return true;
        return MigrationReflection.hasField(crafter, "outputBuffer")
                && ((Number) MigrationReflection.field(MigrationReflection.field(crafter, "outputBuffer"), "size")).longValue() > 0;
    }

    private static PatternMigrationSource source(Object owner, IGridNode anchor, InternalInventory inventory,
            Supplier<InternalInventory> current, BooleanSupplier busy, int priority, int first, int count,
            boolean hint, Runnable begin, Runnable end) {
        return new PatternMigrationSource(owner, anchor, inventory, current, busy, priority, first, count, hint, begin, end);
    }
}
