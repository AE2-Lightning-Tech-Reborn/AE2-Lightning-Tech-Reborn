package com.moakiee.ae2lt.integration.mekanism;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.junit.jupiter.api.Test;

class MekanismLaserCreditTest {
    @Test
    void creditRunsOnceAfterTheRootTransactionCloses() {
        var credits = new AtomicInteger();
        try (var root = Transaction.openRoot()) {
            MekanismArmorIntegration.LaserCredit.enqueue(root, credits::incrementAndGet);
            assertEquals(0, credits.get());
            root.commit();
        }
        assertEquals(1, credits.get());
    }

    @Test
    void anAbortedLaserOrOuterTransactionCannotCreditArmor() {
        var credits = new AtomicInteger();
        try (var root = Transaction.openRoot()) {
            MekanismArmorIntegration.LaserCredit.enqueue(root, credits::incrementAndGet);
        }
        try (var root = Transaction.openRoot()) {
            try (var inner = Transaction.open(root)) {
                MekanismArmorIntegration.LaserCredit.enqueue(inner, credits::incrementAndGet);
                inner.commit();
            }
        }
        assertEquals(0, credits.get());
    }

    @Test
    void anAbortedInnerLaserDoesNotCancelASeparateCommittedLaser() {
        var credits = new AtomicInteger();
        try (var root = Transaction.openRoot()) {
            MekanismArmorIntegration.LaserCredit.enqueue(root, credits::incrementAndGet);
            try (var inner = Transaction.open(root)) {
                MekanismArmorIntegration.LaserCredit.enqueue(inner, credits::incrementAndGet);
            }
            root.commit();
        }
        assertEquals(1, credits.get());
    }
}
