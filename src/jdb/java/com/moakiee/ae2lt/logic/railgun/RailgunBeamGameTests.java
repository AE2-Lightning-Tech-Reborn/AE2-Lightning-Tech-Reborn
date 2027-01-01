package com.moakiee.ae2lt.logic.railgun;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import appeng.api.config.Actionable;
import appeng.api.ids.AEComponents;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.item.railgun.RailgunChargeTier;
import com.moakiee.ae2lt.item.railgun.RailgunExecutionMode;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.network.railgun.RailgunBeamChainFxPacket;
import com.moakiee.ae2lt.network.railgun.RailgunBeamUpdatePacket;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Real ME grid and beam settlement, with a mounted fault-injection store for rollback checks. */
@GameTestHolder("ae2lt_railgun")
@PrefixGameTestTemplate(false)
public final class RailgunBeamGameTests {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void hvMustPrepayEachBurstIncludingTheFirstPulse(GameTestHelper helper) {
        fixture(helper, true, 0, 0, 100_000, f -> {
            f.gun.set(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT.withChainDamage(false));
            check(!f.fire(), "no HV rejects the first pulse");
            f.expect(0, 0, 100_000);
            check(f.target.getHealth() == 1024, "no first hit without HV");
            f.storage.contents.set(LightningKey.HIGH_VOLTAGE, 1);
            var burst = new RailgunBeamService.BeamState(InteractionHand.MAIN_HAND, f.player.tickCount);
            check(f.fire(burst), "one HV starts the beam");
            f.expect(0, 0, 99_600);
            check(f.target.getHealth() == 1004, "first paid pulse hits");
            for (int pulse = 2; pulse <= 8; pulse++) {
                check(f.fire(burst), "paid pulse " + pulse);
            }
            f.target.invulnerableTime = 0;
            check(!f.fire(burst), "pulse nine requires another HV");
            check(!f.fire(), "restarting the beam cannot grant a free first hit");
            check(f.target.getHealth() == 1004, "unpaid pulses never hit");
            f.expect(0, 0, 96_800);
            f.storage.contents.set(LightningKey.HIGH_VOLTAGE, 1);
            check(f.fire(burst), "pulse nine succeeds once funded");
            f.expect(0, 0, 96_400);
            check(!f.fire(), "a new press cannot use the previous burst's remaining credit");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void chargedTiersPayOnlyTheDifferenceBeforeUnlock(GameTestHelper helper) {
        fixture(helper, true, 256, 0, 1_000_000, f -> {
            f.player.setPos(f.player.position().add(0, 150, 0));
            f.target.setPos(f.target.position().add(0, 150, 0));
            f.startCharge();
            f.hold(9);
            f.expect(256, 0, 991_000);
            f.hold(1);
            f.expect(224, 0, 982_000);
            f.hold(13);
            f.expect(224, 0, 969_000);
            f.hold(1);
            f.expect(160, 0, 936_000);
            f.hold(15);
            f.expect(160, 0, 876_000);
            f.hold(1);
            f.expect(0, 0, 712_000);
            f.hold(1);
            f.expect(0, 0, 702_000);
            check(f.target.getHealth() == 1024, "tier payment does not fire");
            f.player.releaseUsingItem();
            f.expect(0, 0, 702_000);
            check(f.target.getHealth() == 424, "prepaid EHV3 fires after consuming the last EHV");
            check(!f.gun.has(ModDataComponents.RAILGUN_CHARGE_TICKS.get()), "release clears charge display");
            f.gun.set(ModDataComponents.RAILGUN_CHARGE_TICKS.get(), 40L);
            f.gun.releaseUsing(f.level, f.player, 0);
            check(f.target.getHealth() == 424, "stale charge ticks cannot replay a paid shot");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void failedTierRollsBackAndPreservesOnlyPaidCharge(GameTestHelper helper) {
        fixture(helper, true, 16, 255, 1_000_000, f -> {
            f.startCharge();
            f.hold(10);
            check(!f.player.isUsingItem(), "unpaid first tier stops");
            f.expect(16, 255, 990_000);
            f.storage.contents.set(LightningKey.HIGH_VOLTAGE, 256);
            f.storage.shortKey = LightningKey.HIGH_VOLTAGE;
            f.startCharge();
            f.hold(10);
            check(!f.player.isUsingItem(), "short compensation cannot unlock tier one");
            f.expect(16, 256, 980_000);
            f.storage.shortKey = null;
            f.startCharge();
            f.hold(10);
            f.expect(0, 0, 962_000);
            f.hold(14);
            f.expect(0, 0, 948_000);
            f.hold(20);
            check(f.gun.get(ModDataComponents.RAILGUN_CHARGE_TICKS.get()) == 10L, "failed upgrade holds tier one");
            f.player.releaseUsingItem();
            f.expect(0, 0, 948_000);
            check(f.target.getHealth() == 924, "only the paid EHV1 damage is released");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void insufficientChargeFeDoesNotBuyTheNextTier(GameTestHelper helper) {
        fixture(helper, true, 96, 0, 63_999, f -> {
            f.startCharge();
            f.hold(24);
            f.expect(64, 0, 31_999);
            f.player.releaseUsingItem();
            f.expect(64, 0, 31_999);
            check(f.target.getHealth() == 924, "one FE short of tier two keeps tier one");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void acceleratedChargePaysOnCrossingAndCancellationClearsCredit(GameTestHelper helper) {
        fixture(helper, true, 64, 0, 1_000_000, f -> {
            for (int i = 0; i < 2; i++) {
                check(RailgunModuleStorage.INSTANCE.installOne(f.gun, ModItems.RAILGUN_MODULE_ACCELERATION.toStack()),
                        "install acceleration");
            }
            f.startCharge();
            f.hold(3);
            f.expect(64, 0, 997_000);
            f.hold(1);
            f.expect(32, 0, 988_000);
            f.player.stopUsingItem();
            check(!f.gun.has(ModDataComponents.RAILGUN_CHARGE_TICKS.get()), "cancel clears HUD");
            f.startCharge();
            f.hold(4);
            f.expect(0, 0, 976_000);
            f.player.releaseUsingItem();
            check(f.target.getHealth() == 924, "cancelled shot did no damage");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void compensatesOnlyMissingEhvWithoutChangingDamage(GameTestHelper helper) {
        fixture(helper, true, 10, 512, 100_000, f -> {
            check(f.fire(), "mixed EHV/HV payment succeeds");
            f.expect(0, 416, 96_000);
            check(f.target.getHealth() == 824, "compensated beam keeps 200 EHV damage");
            check(f.fire(), "full HV compensation succeeds");
            f.expect(0, 160, 92_000);
            check(f.target.getHealth() == 624, "compensated beam retains EHV hurt-cooldown bypass");
            check(!f.fire(), "insufficient HV stops instead of downgrading");
            f.expect(0, 160, 92_000);
            check(f.target.getHealth() == 624, "failed payment deals no damage");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void chargeAndCompensationAreIndependent(GameTestHelper helper) {
        fixture(helper, false, 3, 31, 100_000, f -> {
            var storage = RailgunModuleStorage.INSTANCE;
            check(storage.installOne(f.gun, ModItems.RAILGUN_MODULE_CHARGE.toStack()), "charge only");
            check(RailgunModuleStorage.canCharge(f.gun) && !f.fire(), "no substitution from charge");
            check(storage.installOne(f.gun, ModItems.MODULE_COMPENSATION.toStack()), "add compensation");
            check(!RailgunPayment.tryPay(f.player, f.gun, RailgunModuleStorage.effective(f.gun),
                    LightningKey.EXTREME_HIGH_VOLTAGE, 5, 100), "one HV short");
            f.expect(3, 31, 100_000);
            f.storage.contents.set(LightningKey.HIGH_VOLTAGE, 32);
            check(RailgunPayment.tryPay(f.player, f.gun, RailgunModuleStorage.effective(f.gun),
                    LightningKey.EXTREME_HIGH_VOLTAGE, 5, 100), "exact payment");
            f.expect(0, 0, 99_900);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void compensationDoesNotRequireCharge(GameTestHelper helper) {
        fixture(helper, false, 8, 1024, 100_000, f -> {
            check(!f.fire(), "EHV beam module alone does not grant compensation");
            f.expect(8, 1024, 100_000);
            check(RailgunModuleStorage.INSTANCE.installOne(f.gun, ModItems.MODULE_COMPENSATION.toStack()), "install compensation");
            check(f.fire(), "compensation alone enables substitution");
            f.expect(0, 896, 96_000);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void insufficientFeLeavesBothLightningStocksIntact(GameTestHelper helper) {
        fixture(helper, true, 8, 128, 0, f -> {
            check(!f.fire(), "missing FE stops beam");
            f.expect(8, 128, 0);
            check(f.target.getHealth() == 1024, "no unpaid damage");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void modulationShortfallsRefundBothStocksAndFe(GameTestHelper helper) {
        fixture(helper, true, 8, 128, 100_000, f -> {
            f.storage.shortKey = LightningKey.EXTREME_HIGH_VOLTAGE;
            check(!f.fire(), "EHV modulation shortfall rejects shot");
            f.expect(8, 128, 100_000);
            f.storage.shortKey = LightningKey.HIGH_VOLTAGE;
            check(!f.fire(), "HV modulation shortfall rejects shot");
            f.expect(8, 128, 100_000);
            check(f.target.getHealth() == 1024, "rollback does not deal damage");
            f.storage.shortKey = null;
            check(f.fire(), "shot succeeds after storage recovers");
            f.expect(0, 0, 96_000);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void forcedExecutionUsesImpactDistanceAndSplashSwitch(GameTestHelper helper) {
        fixture(helper, true, 512, 0, 100_000_000, f -> {
            check(RailgunModuleStorage.INSTANCE.installOne(f.gun, ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.toStack()),
                    "install overload execution");
            var settings = RailgunSettings.DEFAULT.withSound(false).withChainDamage(false)
                    .withExecutionMode(RailgunExecutionMode.FORCED);
            // Keep the shot clear of neighboring GameTest fixtures.
            f.player.setPos(f.player.position().add(0, 48, 0));
            f.player.setXRot(0);
            Vec3 impact = f.player.position().add(0, 1, 6);
            var direct = protectedCrystal(f.level, impact);
            var edge = protectedCrystal(f.level, impact.add(6, 0, 0));
            var outside = protectedCrystal(f.level, impact.add(0, 6.01, 0));
            try {
                f.gun.set(ModDataComponents.RAILGUN_SETTINGS.get(), settings.withChargedSplash(false));
                RailgunFireService.fireCharged(f.level, f.player, f.gun, RailgunChargeTier.EHV3);
                check(direct.isRemoved(), "direct forced execution still works with splash off");
                check(!edge.isRemoved() && !outside.isRemoved(), "pulse alone cannot execute");
                f.expect(256, 0, 79_800_000);

                direct = protectedCrystal(f.level, impact);
                f.gun.set(ModDataComponents.RAILGUN_SETTINGS.get(), settings);
                RailgunFireService.fireCharged(f.level, f.player, f.gun, RailgunChargeTier.EHV3);
                check(direct.isRemoved() && edge.isRemoved(), "direct and six-block edge both execute");
                check(!outside.isRemoved(), "vertical distance just over six is outside execution");
                f.expect(0, 0, 39_600_000);
            } finally {
                direct.discard();
                edge.discard();
                outside.discard();
            }
        });
    }

    private static EndCrystal protectedCrystal(ServerLevel level, Vec3 pos) {
        var crystal = new EndCrystal(level, pos.x, pos.y, pos.z);
        crystal.setInvulnerable(true);
        check(level.addFreshEntity(crystal), "spawn protected crystal");
        return crystal;
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void onlyLivingTargetsOtherThanArmorStandsRelayChains(GameTestHelper helper) {
        fixture(helper, true, 96, 0, 1_000_000, f -> {
            check(RailgunModuleStorage.INSTANCE.installOne(f.gun, ModItems.RAILGUN_MODULE_COMPUTE.toStack()),
                    "install compute");
            f.gun.set(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT.withSound(false).withEhvBeam(true));
            f.player.setPos(f.player.position().add(0, 102, 0));
            f.player.setXRot(0);
            Vec3 center = f.player.position().add(0, 1, 6);
            var primary = protectedCrystal(f.level, center);
            var stand = new ArmorStand(f.level, center.x, center.y, center.z + 2);
            var boat = new Boat(f.level, center.x - 4, center.y, center.z);
            var far = new Cow(EntityType.COW, f.level);
            f.target.setPos(center.add(4, 0, 0));
            far.setPos(center.add(0, 14, 0));
            check(f.level.addFreshEntity(stand) && f.level.addFreshEntity(boat) && f.level.addFreshEntity(far),
                    "spawn mixed targets");
            try {
                check(f.fire() && f.target.getHealth() == 1024, "crystal beam hit cannot start an endpoint chain");
                RailgunFireService.fireCharged(f.level, f.player, f.gun, RailgunChargeTier.EHV1);
                check(boat.isRemoved() && f.target.getHealth() < 1024, "splash hits both non-living and living targets");
                check(far.getHealth() == far.getMaxHealth(), "crystal cannot start a second chain via splash");
                primary.discard();
                float before = f.target.getHealth();
                check(f.fire() && f.target.getHealth() == before, "armor stand cannot relay beam");
                RailgunFireService.fireCharged(f.level, f.player, f.gun, RailgunChargeTier.EHV1);
                check(far.getHealth() == far.getMaxHealth(), "armor stand cannot relay charged shot");
                f.expect(0, 0, 976_000);

                var ctx = new DamageContext(100, .8, .92, 3, 2, 16, false, false, false);
                var chain = RailgunChainResolver.resolveChainFromPoint(f.level, f.player, center, ctx);
                check(chain.size() == 2 && chain.getFirst().target() == f.target && chain.getLast().target() == far,
                        "empty endpoint skips nearer stand and continues to both mobs");
                var forks = RailgunChainResolver.resolveChainForkedFrom(f.level, f.player, f.target, ctx,
                        java.util.Set.of(), null);
                check(forks.size() == 1 && forks.getFirst().target() == far, "forks skip the closer stand");
                RailgunFireService.applyAll(f.level, f.player, chain, ctx);
                check(far.getHealth() < far.getMaxHealth(), "ordinary living chain still deals damage");
            } finally {
                primary.discard();
                stand.discard();
                boat.discard();
                far.discard();
                f.target.discard();
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void beamPacketsPreserveModeAcrossWire(GameTestHelper helper) {
        var id = UUID.randomUUID();
        var from = new Vec3(1, 2, 3);
        var to = new Vec3(4, 5, 6);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            for (boolean ehv : new boolean[]{false, true}) {
                for (boolean active : new boolean[]{false, true}) {
                    var packet = new RailgunBeamUpdatePacket(id, from, to, active, ehv);
                    RailgunBeamUpdatePacket.STREAM_CODEC.encode(buf, packet);
                    check(packet.equals(RailgunBeamUpdatePacket.STREAM_CODEC.decode(buf)), "beam mode wire round trip");
                    check(buf.readableBytes() == 0, "no unread beam payload");
                }
                var chain = new RailgunBeamChainFxPacket(id, from, List.of(from, to), false, ehv);
                RailgunBeamChainFxPacket.STREAM_CODEC.encode(buf, chain);
                check(chain.equals(RailgunBeamChainFxPacket.STREAM_CODEC.decode(buf)), "chain mode wire round trip");
                check(buf.readableBytes() == 0, "no unread chain payload");
            }
        } finally { buf.release(); }
        helper.succeed();
    }

    private static void fixture(GameTestHelper helper, boolean equipped, long ehv, long hv, long fe, Consumer<Fixture> test) {
        var level = helper.getLevel();
        level.setWeatherParameters(10000, 0, false, false);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "BeamPaymentQA"));
        player.getInventory().clearContent();
        var gun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
        RailgunStructuralCore.setCore(gun, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
        check(RailgunModuleStorage.INSTANCE.installOne(gun, ModItems.ENERGY_MODULE_T3.toStack()), "install FE module");
        check(RailgunModuleStorage.INSTANCE.installOne(gun, ModItems.RAILGUN_MODULE_EHV_BEAM.toStack()), "install EHV module");
        if (equipped) {
            check(RailgunModuleStorage.INSTANCE.installOne(gun, ModItems.RAILGUN_MODULE_CHARGE.toStack()), "install charge");
            check(RailgunModuleStorage.INSTANCE.installOne(gun, ModItems.MODULE_COMPENSATION.toStack()), "install compensation");
        }
        gun.set(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT.withEhvBeam(true).withChainDamage(false).withSound(false));
        RailgunEnergyBuffer.write(gun, fe);
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        var base = helper.absolutePos(new BlockPos(2, 2, 2));
        var wap = base.north();
        level.setBlockAndUpdate(base, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(wap, AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
        gun.set(AEComponents.WIRELESS_LINK_TARGET, GlobalPos.of(level.dimension(), wap));
        player.setPos(base.getX() + .5, base.getY() + 1, base.getZ() + .5);
        player.setYRot(0);
        player.setXRot(8);
        var cow = new Cow(EntityType.COW, level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
        cow.setHealth(1024);
        cow.setPos(base.getX() + .5, base.getY() + 1, base.getZ() + 6.5);
        level.addFreshEntity(cow);
        var storage = new FaultStorage();
        storage.contents.set(LightningKey.EXTREME_HIGH_VOLTAGE, ehv);
        storage.contents.set(LightningKey.HIGH_VOLTAGE, hv);
        helper.runAfterDelay(50, () -> {
            var bound = RailgunBinding.resolve(gun, player);
            check(bound.success(), "real ME wireless access point active");
            var service = bound.grid().getStorageService();
            IStorageProvider provider = mounts -> mounts.mount(storage);
            service.addGlobalStorageProvider(provider);
            try {
                test.accept(new Fixture(level, player, gun, cow, storage));
                helper.succeed();
            } catch (Throwable failure) {
                failure.printStackTrace();
                helper.fail(failure.toString());
            } finally { service.removeGlobalStorageProvider(provider); }
        });
    }

    private record Fixture(ServerLevel level, ServerPlayer player, ItemStack gun, Cow target, FaultStorage storage) {
        void startCharge() {
            gun.use(level, player, InteractionHand.MAIN_HAND);
            check(player.isUsingItem() && player.getUseItem() == gun, "start using the railgun");
        }

        void hold(int ticks) {
            for (int i = 0; i < ticks; i++) {
                check(player.isUsingItem(), "charge ended early");
                gun.onUseTick(level, player, player.getUseItemRemainingTicks());
            }
        }

        boolean fire() {
            return fire(new RailgunBeamService.BeamState(InteractionHand.MAIN_HAND, player.tickCount - 5));
        }

        boolean fire(RailgunBeamService.BeamState state) {
            try {
                var settle = RailgunBeamService.class.getDeclaredMethod("settle", ServerLevel.class, ServerPlayer.class,
                        ItemStack.class, RailgunBeamService.BeamState.class, int.class);
                settle.setAccessible(true);
                return (boolean) settle.invoke(null, level, player, gun, state, 5);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }

        void expect(long ehv, long hv, long fe) {
            check(storage.contents.get(LightningKey.EXTREME_HIGH_VOLTAGE) == ehv, "EHV stock mismatch");
            check(storage.contents.get(LightningKey.HIGH_VOLTAGE) == hv, "HV stock mismatch");
            check(RailgunEnergyBuffer.read(gun) == fe, "FE stock mismatch " + RailgunEnergyBuffer.read(gun) + " expected " + fe);
        }
    }

    private static final class FaultStorage implements MEStorage {
        final KeyCounter contents = new KeyCounter();
        AEKey shortKey;

        @Override public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
            long got = Math.min(amount, contents.get(what));
            if (mode == Actionable.MODULATE) {
                if (what.equals(shortKey) && got > 0) got--;
                contents.remove(what, got);
            }
            return got;
        }

        @Override public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
            if (mode == Actionable.MODULATE) contents.add(what, amount);
            return amount;
        }

        @Override public void getAvailableStacks(KeyCounter out) { out.addAll(contents); }
        @Override public Component getDescription() { return Component.literal("Beam payment test storage"); }
    }
}
