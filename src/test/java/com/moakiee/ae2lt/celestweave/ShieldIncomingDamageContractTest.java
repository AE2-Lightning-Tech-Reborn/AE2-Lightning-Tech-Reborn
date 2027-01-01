package com.moakiee.ae2lt.celestweave;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class ShieldIncomingDamageContractTest {

    @Test
    void shieldsDecideAndPayAtTheEndOfIncomingDamage() throws Exception {
        String source = handlerSource();
        int incomingStart = source.indexOf("public static void onShieldIncoming");
        int preStart = source.indexOf("private static ActiveCapability collectMitigation");
        String incoming = source.substring(incomingStart, preStart);

        assertTrue(annotationBefore(source, incomingStart).contains(
                "@SubscribeEvent(priority = EventPriority.LOWEST)"));
        assertTrue(incoming.contains("float incoming = event.getAmount()"));
        assertTrue(incoming.contains("payMitigationLightning(player, mitigation, staged"));
        assertTrue(incoming.contains("event.setAmount(afterMitigation)"));
        assertTrue(incoming.contains("event.setCanceled(true)"));
        assertTrue(incoming.indexOf("payMitigationLightning") < incoming.indexOf("event.setCanceled(true)"));
    }

    @Test
    void bothPartialAndFullMitigationUseOneReflectionAfterShieldPayment() throws Exception {
        String source = handlerSource();
        int incoming = source.indexOf("public static void onShieldIncoming");
        int payment = source.indexOf("payMitigationLightning(", incoming);
        int reflection = source.indexOf("reflectIncomingDamage(player,", incoming);
        assertTrue(reflection > payment);
        assertTrue(reflection == source.lastIndexOf("reflectIncomingDamage(player,"));
        assertFalse(source.contains("LivingDamageEvent.Pre"));
    }

    private static String handlerSource() throws Exception {
        return Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/celestweave/CelestweaveArmorDamageHandler.java"));
    }

    private static String annotationBefore(String source, int methodStart) {
        int annotationStart = source.lastIndexOf("@SubscribeEvent", methodStart);
        return source.substring(annotationStart, methodStart);
    }
}
