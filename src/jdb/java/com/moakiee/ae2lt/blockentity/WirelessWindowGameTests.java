package com.moakiee.ae2lt.blockentity;

import java.util.ArrayList;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity.IOSpeedMode;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.LoggerFactory;

@GameTestHolder(AE2LightningTech.MODID)
@PrefixGameTestTemplate(false)
public final class WirelessWindowGameTests {
    private WirelessWindowGameTests() {}

    @GameTest(template = "wireless_io_empty", batch = "interface_windows", timeoutTicks = 2600)
    public static void normalImportFindsOneTickOutputs(GameTestHelper helper) {
        checkWindows(helper, IOSpeedMode.NORMAL);
    }

    @GameTest(template = "wireless_io_empty", batch = "interface_windows", timeoutTicks = 2600)
    public static void fastImportFindsOneTickOutputs(GameTestHelper helper) {
        checkWindows(helper, IOSpeedMode.FAST);
    }

    private static void checkWindows(GameTestHelper helper, IOSpeedMode mode) {
        int period = 20;
        int start = 500;
        int end = 2500;
        var fixture = WirelessInterfaceGameTests.createFixture(helper, period);
        var owner = fixture.blockEntity();
        owner.setIOSpeedMode(mode);
        var key = AEItemKey.of(Items.STONE);
        var clock = new WirelessInterfaceGameTests.GridStartClock();
        boolean[] transferred = new boolean[period];
        helper.onEachTick(() -> {
            long tick = clock.tick(helper, owner);
            if (tick < start) return;
            helper.assertTrue(owner.getMainNode().isActive(), "inactive grid during transient output");
            if (tick > start && tick <= end) {
                int prior = (int) ((tick - 1) % period);
                if (!transferred[prior]) {
                    var inventory = fixture.inventories()[prior];
                    if (inventory.isEmpty()) transferred[prior] = true;
                    else inventory.setItem(0, ItemStack.EMPTY);
                }
            }
            if (tick < end) {
                int phase = (int) (tick % period);
                if (!transferred[phase]) fixture.inventories()[phase].setItem(0, key.toStack(1));
            }
            if (tick != end + 10) return;
            var missed = new ArrayList<Integer>();
            for (int phase = 0; phase < period; phase++) {
                if (!transferred[phase]) missed.add(phase);
            }
            checkStored(helper, owner, key, period - missed.size());
            String report = "Transient output mode=" + mode + " missed=" + missed;
            LoggerFactory.getLogger("ae2lt-wireless-io-test").info(report);
            helper.assertTrue(missed.size() < period, report);
            if (Boolean.getBoolean("ae2lt.interface.acceptance")) helper.assertTrue(missed.isEmpty(), report);
            helper.succeed();
        });
    }

    @GameTest(template = "wireless_io_empty", batch = "interface_sparse", timeoutTicks = 560)
    public static void oneHotTargetKeepsUpAcrossColdFleetHandoff(GameTestHelper helper) {
        var fixture = WirelessInterfaceGameTests.createFixture(helper, 1024);
        var owner = fixture.blockEntity();
        var clock = new WirelessInterfaceGameTests.GridStartClock();
        var key = AEItemKey.of(Items.STONE);
        int[] produced = new int[2];
        helper.onEachTick(() -> {
            long tick = clock.tick(helper, owner);
            if (tick < 100) return;
            helper.assertTrue(owner.getMainNode().isActive(), "inactive grid during handoff");
            if (tick < 500) {
                int stage = tick < 300 ? 0 : 1;
                var hot = fixture.inventories()[stage == 0 ? 0 : 1023];
                if (hot.isEmpty()) {
                    hot.setItem(0, key.toStack(64));
                    produced[stage]++;
                } else {
                    helper.assertTrue(tick < 100 + stage * 200 + 21 && produced[stage] == 1,
                            "hot target blocked at tick " + tick);
                }
            }
            if (tick != 510) return;
            for (var inventory : fixture.inventories()) helper.assertTrue(inventory.isEmpty(), "undrained output");
            checkStored(helper, owner, key, 64L * (produced[0] + produced[1]));
            LoggerFactory.getLogger("ae2lt-wireless-io-test").info(
                    "Sparse import batches first={} last={}", produced[0], produced[1]);
            helper.succeed();
        });
    }

    private static void checkStored(GameTestHelper helper, OverloadedInterfaceBlockEntity owner,
                                    AEItemKey key, long expected) {
        var storage = owner.getMainNode().getGrid().getStorageService().getInventory();
        long stored = storage.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, IActionSource.empty());
        helper.assertTrue(stored == expected && owner.benchmarkBufferedImportAmount() == 0,
                "expected " + expected + " in ME, got " + stored + ", buffer=" + owner.benchmarkBufferedImportAmount());
    }
}
