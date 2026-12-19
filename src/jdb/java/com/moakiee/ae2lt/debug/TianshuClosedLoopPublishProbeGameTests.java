package com.moakiee.ae2lt.debug;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.GridHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.blockentity.TianshuPatternStorageBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanner;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockTemplate;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopDiscoveryService;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternDecoder;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternValidator;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.thunderbolt.core.crafting.loop.ClosedLoopPatternDetails;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** TEMP probe: why does a stored closed-loop pattern not reach AE2's crafting index? */
public final class TianshuClosedLoopPublishProbeGameTests {
    private static void log(String s) { System.out.println("[CLPROBE] " + s); }

    public static void publish(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(3, 2, 3));
        var direction = Direction.NORTH;
        var build = TianshuJdbHarness.class.getDeclaredMethod("buildComplete", ServerLevel.class, BlockPos.class, Direction.class);
        build.setAccessible(true);
        build.invoke(null, level, pos, direction);
        var controller = (TianshuSupercomputerControllerBlockEntity) level.getBlockEntity(pos);
        controller.initializeIdentityFromItem(ItemStack.EMPTY);
        controller.scanNow();
        log("formed=" + controller.isFormed() + " issues=" + controller.issueText());
        var portPos = TianshuMultiblockScanner.worldPos(pos, TianshuMultiblockTemplate.LOWER_PORT, direction);
        var port = (TianshuSupercomputerPortBlockEntity) level.getBlockEntity(portPos);
        var cooling = TianshuJdbHarness.class.getDeclaredMethod("coolingPosition", BlockPos.class, Direction.class, int.class);
        cooling.setAccessible(true);
        var storagePos = (BlockPos) cooling.invoke(null, pos, direction, 0);
        var storage = (TianshuPatternStorageBlockEntity) level.getBlockEntity(storagePos);
        var seedPos = (BlockPos) cooling.invoke(null, pos, direction, 1);
        var seedDrive = (com.moakiee.ae2lt.blockentity.TianshuSeedStorageBlockEntity) level.getBlockEntity(seedPos);
        seedDrive.getCellInventory().setItemDirect(0, appeng.core.definitions.AEItems.ITEM_CELL_1K.stack());

        var networkPos = pos.offset(12, 0, 0);
        level.setBlockAndUpdate(networkPos, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(networkPos.east(), AEBlocks.PATTERN_PROVIDER.block().defaultBlockState());
        var providerBe = (appeng.blockentity.crafting.PatternProviderBlockEntity) level.getBlockEntity(networkPos.east());
        var output = AEItemKey.of(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        {
            var raw = com.moakiee.ae2lt.recipe.compat.LegacyRecipeAccess.byId(com.moakiee.ae2lt.recipe.compat.LegacyRecipeAccess.manager(level), net.minecraft.resources.Identifier.withDefaultNamespace("netherite_upgrade_smithing_template")).orElseThrow();
            var holder = new net.minecraft.world.item.crafting.RecipeHolder<>(raw.id(), (net.minecraft.world.item.crafting.CraftingRecipe) raw.value());
            var grid = new ItemStack[9];
            for (int i = 0; i < 9; i++) grid[i] = new ItemStack(Items.DIAMOND);
            grid[1] = new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
            grid[4] = new ItemStack(Items.NETHERRACK);
            var enc = PatternDetailsHelper.encodeCraftingPattern(holder, grid, new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 2), false, true);
            net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, enc, t -> t.putString("encodePlayer", "Yang120"));
            log("crafting decode=" + PatternDetailsHelper.decodePattern(enc, level));
            providerBe.getLogic().getPatternInv().setItemDirect(0, enc);
        }
        providerBe.getLogic().updatePatterns();
        helper.runAfterDelay(2, () -> { GridHelper.createConnection(port.getMainNode().getNode(), providerBe.getMainNode().getNode()); providerBe.getLogic().updatePatterns(); });

        helper.runAfterDelay(40, () -> {
            var grid = port.getGrid();
            var crafting = grid.getCraftingService();
            log("port formed=" + port.isFormed() + " nodeActive=" + port.getMainNode().isActive()
                    + " ordinaryForPaper=" + count(crafting.getCraftingFor(output)));
            log("providerGrid==portGrid " + (providerBe.getMainNode().getGrid() == grid) + " providerActive=" + providerBe.getMainNode().isActive() + " nodes=" + grid.size() + " providerPatterns=" + providerBe.getLogic().getAvailablePatterns().size() + " pinv=" + providerBe.getLogic().getPatternInv().getStackInSlot(0) + " decode=" + PatternDetailsHelper.decodePattern(providerBe.getLogic().getPatternInv().getStackInSlot(0), level));
            var candidates = ClosedLoopDiscoveryService.discover(crafting, level, output);
            log("discovered=" + candidates.size());
            if (candidates.isEmpty()) { helper.fail("no candidates"); return; }
            var payload = candidates.get(0).payload();
            log("validate=" + ClosedLoopPatternValidator.validate(payload, level));
            var item = (ClosedLoopPatternItem) ModItems.CLOSED_LOOP_PATTERN.get();
            var stack = item.createStack(payload, level.registryAccess());
            var reread = item.readPayload(stack, level);
            log("reread present=" + reread.isPresent() + " equal=" + reread.map(payload::equals).orElse(false));
            var decoded = ClosedLoopPatternDecoder.decodePayload(reread.orElse(payload), level);
            log("decodePayload valid=" + decoded.valid() + " " + decoded.validation()
                    + " membersAvailable=" + controller.membersAreAvailable(decoded.members()));
            log("seedInsert=" + controller.insertReusableSeed(output, 1, appeng.api.config.Actionable.MODULATE));
            var rest = storage.getTerminalPatternInventory().insertItem(0, stack, false);
            log("inserted=" + rest.isEmpty() + " storagePatterns=" + storage.patterns().size()
                    + " repo=" + controller.getClosedLoopPatternRepository());
            var available = controller.getAvailablePatterns();
            log("controller.getAvailablePatterns=" + available.size());
            try {
                var direct = decoded.createDetails(AEItemKey.of(stack), level, null, p -> java.util.Map.of());
                log("createDetails ok " + direct);
            } catch (Throwable t) {
                log("createDetails threw " + t);
                t.printStackTrace(System.out);
            }
            helper.runAfterDelay(10, () -> {
                long loops = 0;
                for (var p : crafting.getCraftingFor(output)) if (p instanceof ClosedLoopPatternDetails) loops++;
                log("after refresh closedLoopForPaper=" + loops + " all=" + count(crafting.getCraftingFor(output)));
                if (loops == 0) { helper.fail("closed loop not published"); return; }
                // Phase 2: member provider disappears, then returns (world-load ordering).
                var memberStack = providerBe.getLogic().getPatternInv().getStackInSlot(0).copy();
                providerBe.getLogic().getPatternInv().setItemDirect(0, ItemStack.EMPTY);
                providerBe.getLogic().updatePatterns();
                helper.runAfterDelay(10, () -> {
                    long gone = 0;
                    for (var p : crafting.getCraftingFor(output)) if (p instanceof ClosedLoopPatternDetails) gone++;
                    log("after member removed closedLoop=" + gone);
                    providerBe.getLogic().getPatternInv().setItemDirect(0, memberStack);
                    providerBe.getLogic().updatePatterns();
                    helper.runAfterDelay(20, () -> {
                        long back = 0;
                        for (var p : crafting.getCraftingFor(output)) if (p instanceof ClosedLoopPatternDetails) back++;
                        log("after member restored closedLoop=" + back + " controllerAvail=" + controller.getAvailablePatterns().size());
                        if (back > 0) helper.succeed(); else helper.fail("closed loop not republished after member returned");
                    });
                });
            });
        });
    }


    public static void publishViaMatrix(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(3, 2, 3));
        var direction = Direction.NORTH;
        var build = TianshuJdbHarness.class.getDeclaredMethod("buildComplete", ServerLevel.class, BlockPos.class, Direction.class);
        build.setAccessible(true);
        build.invoke(null, level, pos, direction);
        var controller = (TianshuSupercomputerControllerBlockEntity) level.getBlockEntity(pos);
        controller.initializeIdentityFromItem(ItemStack.EMPTY);
        controller.scanNow();
        var portPos = TianshuMultiblockScanner.worldPos(pos, TianshuMultiblockTemplate.LOWER_PORT, direction);
        var port = (TianshuSupercomputerPortBlockEntity) level.getBlockEntity(portPos);
        var cooling = TianshuJdbHarness.class.getDeclaredMethod("coolingPosition", BlockPos.class, Direction.class, int.class);
        cooling.setAccessible(true);
        var storage = (TianshuPatternStorageBlockEntity) level.getBlockEntity((BlockPos) cooling.invoke(null, pos, direction, 0));

        var mdir = Direction.EAST;
        var matrixPos = pos.offset(0, 0, 30);
        BlockPos patternPos = null;
        var portLocal = new BlockPos(6, 5, 3);
        for (var entry : com.moakiee.ae2lt.logic.craft.MatrixMultiblockTemplate.entries()) {
            var local = entry.localPos();
            var world = com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanner.worldPos(matrixPos, local, mdir);
            var state = switch (entry.role()) {
                case CASING -> com.moakiee.ae2lt.registry.ModBlocks.MATTER_WARPING_MATRIX_CASING.get().defaultBlockState();
                case CONSTRAINT_FRAME -> com.moakiee.ae2lt.registry.ModBlocks.MATTER_WARPING_MATRIX_CONSTRAINT_FRAME.get().defaultBlockState();
                case GLASS -> com.moakiee.ae2lt.registry.ModBlocks.MATTER_WARPING_MATRIX_GLASS.get().defaultBlockState();
                case CONTROLLER -> com.moakiee.ae2lt.registry.ModBlocks.MATTER_WARPING_MATRIX_CONTROLLER.get().defaultBlockState()
                        .setValue(com.moakiee.ae2lt.block.MatrixControllerBlock.FACING, mdir);
                case PORT_CANDIDATE -> (local.equals(portLocal) ? com.moakiee.ae2lt.registry.ModBlocks.MATTER_WARPING_MATRIX_PORT.get()
                        : com.moakiee.ae2lt.registry.ModBlocks.MATTER_WARPING_MATRIX_CONSTRAINT_FRAME.get()).defaultBlockState();
                case PATTERN_BAY -> {
                    if (patternPos == null) { patternPos = world; yield com.moakiee.ae2lt.registry.ModBlocks.MATTER_WARPING_MATRIX_PATTERN_STORAGE_T1.get().defaultBlockState(); }
                    yield net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
                }
                case CRAFTING_BAY -> (local.equals(com.moakiee.ae2lt.logic.craft.MatrixMultiblockTemplate.CRAFTING_CENTER_LOCAL)
                        ? com.moakiee.ae2lt.registry.ModBlocks.MATTER_WARPING_MATRIX_MULTIDIMENSIONAL_MAIN_CORE.get()
                        : com.moakiee.ae2lt.registry.ModBlocks.TIANSHU_BLANK_UNIT.get()).defaultBlockState();
                case EMPTY -> net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            };
            level.getChunkAt(world);
            level.setBlock(world, state, 3);
        }
        var power = pos.offset(-3, 0, -3);
        level.setBlockAndUpdate(power, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var output = AEItemKey.of(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        var raw = com.moakiee.ae2lt.recipe.compat.LegacyRecipeAccess.byId(com.moakiee.ae2lt.recipe.compat.LegacyRecipeAccess.manager(level), net.minecraft.resources.Identifier.withDefaultNamespace("netherite_upgrade_smithing_template")).orElseThrow();
        var holder = new net.minecraft.world.item.crafting.RecipeHolder<>(raw.id(), (net.minecraft.world.item.crafting.CraftingRecipe) raw.value());
        var g = new ItemStack[9];
        for (int i = 0; i < 9; i++) g[i] = new ItemStack(Items.DIAMOND);
        g[1] = new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        g[4] = new ItemStack(Items.NETHERRACK);
        var enc = PatternDetailsHelper.encodeCraftingPattern(holder, g, new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 2), false, true);
        var matrix = (com.moakiee.ae2lt.blockentity.MatrixControllerBlockEntity) level.getBlockEntity(matrixPos);
        var patterns = (com.moakiee.ae2lt.blockentity.MatrixPatternStorageBlockEntity) level.getBlockEntity(patternPos);
        patterns.getInventory().setStackInSlot(0, enc);
        final var fMatrixPortPos = com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanner.worldPos(matrixPos, portLocal, mdir);
        helper.runAfterDelay(10, () -> {
            controller.scanNow();
            matrix.scanAndForm(net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level));
            log("matrix formed=" + matrix.isFormed() + " tianshu formed=" + controller.isFormed());
            var mport = (com.moakiee.ae2lt.blockentity.MatrixPortBlockEntity) level.getBlockEntity(fMatrixPortPos);
            var powerNode = GridHelper.getExposedNode(level, power, Direction.UP);
            helper.runAfterDelay(5, () -> {
                GridHelper.createConnection(port.getMainNode().getNode(), mport.getMainNode().getNode());
                var cell = level.getBlockEntity(power) instanceof appeng.blockentity.networking.CreativeEnergyCellBlockEntity c ? c : null;
                if (cell != null) GridHelper.createConnection(port.getMainNode().getNode(), cell.getMainNode().getNode());
                helper.runAfterDelay(30, () -> {
                    var crafting = port.getGrid().getCraftingService();
                    log("matrix: ordinary=" + count(crafting.getCraftingFor(output)) + " storagePatterns=" + patterns.getAvailablePatterns().size());
                    var candidates = ClosedLoopDiscoveryService.discover(crafting, level, output);
                    log("matrix: discovered=" + candidates.size());
                    if (candidates.isEmpty()) { helper.fail("no candidates (matrix)"); return; }
                    var payload = candidates.get(0).payload();
                    var item = (ClosedLoopPatternItem) ModItems.CLOSED_LOOP_PATTERN.get();
                    var stack = item.createStack(payload, level.registryAccess());
                    var decoded = ClosedLoopPatternDecoder.decodePayload(payload, level);
                    log("matrix: valid=" + decoded.valid() + " membersAvailable=" + controller.membersAreAvailable(decoded.members()));
                    for (var m : decoded.members()) {
                        var lookup = com.moakiee.thunderbolt.core.crafting.support.CraftingPatternDelegates.forProviderLookup(m);
                        log("matrix: member " + m.getClass().getName() + " lookup=" + lookup.getClass().getName()
                                + " providers=" + count(((appeng.me.service.CraftingService) crafting).getProviders(lookup)));
                        for (var p : crafting.getCraftingFor(output)) log("matrix: indexed " + p.getClass().getName() + " eq=" + p.equals(lookup) + " hash=" + (p.hashCode()==lookup.hashCode()) + " def=" + p.getDefinition().equals(lookup.getDefinition()));
                    }
                    storage.getTerminalPatternInventory().insertItem(0, stack, false);
                    log("matrix: controllerAvail=" + controller.getAvailablePatterns().size());
                    helper.runAfterDelay(10, () -> {
                        long loops = 0;
                        for (var p : crafting.getCraftingFor(output)) if (p instanceof ClosedLoopPatternDetails) loops++;
                        log("matrix: published closedLoop=" + loops);
                        if (loops > 0) helper.succeed(); else helper.fail("closed loop not published (matrix)");
                    });
                });
            });
        });
    }

    private static int count(Iterable<?> it) { int n = 0; for (var ignored : it) n++; return n; }
}
