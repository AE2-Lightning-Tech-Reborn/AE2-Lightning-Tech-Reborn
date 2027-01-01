package com.moakiee.ae2lt.celestweave;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class ShieldIncomingDamageContractTest {

    @Test
    void shieldsDecideAndPayBeforeVanillaDamageProcessing() throws Exception {
        String source = handlerSource();
        String mixin = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/mixin/LivingEntityIncomingDamageMixin.java"));
        int incomingStart = source.indexOf("public static IncomingDamageResult onIncomingDamage");
        int collectStart = source.indexOf("private static ActiveCapability collectMitigation", incomingStart);
        String incoming = source.substring(incomingStart, collectStart);

        assertFalse(source.contains("LivingHurtEvent"));
        assertFalse(source.contains("LivingDamageEvent"));
        assertTrue(mixin.contains("LivingEntity;isSleeping()Z"));
        assertTrue(mixin.contains("@Local(argsOnly = true) LocalFloatRef mutableAmount"));
        assertTrue(mixin.contains("mutableAmount.set(result.amount())"));
        assertTrue(mixin.contains("cir.setReturnValue(false)"));
        assertFalse(mixin.contains("@WrapMethod"));
        assertFalse(mixin.contains("@WrapOperation"));
        assertFalse(source.contains("beginOriginalDamage"));
        assertTrue(incoming.contains("DeviceCapability.DamageTypeImmunity"));
        assertTrue(incoming.contains("payMitigationLightning(player, mitigation, staged"));
        assertTrue(incoming.contains("IncomingDamageResult.pass(resultAmount)"));
        assertTrue(incoming.contains("IncomingDamageResult.cancel()"));
        assertTrue(source.contains("DamageTypes.FLY_INTO_WALL"));
        int payment = incoming.indexOf("payMitigationLightning");
        int paidCancellation = incoming.indexOf("return new IncomingDamageResult(\"phase_shield\".equals(staged.stage()) ? incoming : 0.0F, true)", payment);
        int reflect = incoming.indexOf("reflectIncomingDamage(player, source, incoming);", paidCancellation);
        assertTrue(payment >= 0 && paidCancellation > payment && reflect > paidCancellation);
        assertFalse(incoming.substring(payment, paidCancellation).contains("markSuppressShieldHitFeedback"));
    }

    private static String handlerSource() throws Exception {
        return Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/celestweave/CelestweaveArmorDamageHandler.java"));
    }
}
