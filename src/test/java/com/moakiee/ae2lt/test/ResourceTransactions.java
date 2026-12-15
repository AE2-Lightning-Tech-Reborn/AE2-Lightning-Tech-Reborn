package com.moakiee.ae2lt.test;

import java.util.function.ToIntFunction;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.resource.Resource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** Executes real handler operations with an explicit commit or rollback. */
public final class ResourceTransactions {
    private ResourceTransactions() {}

    public static <R extends Resource> int extract(ResourceHandler<R> handler, int index, R resource, int amount, boolean commit) {
        return run(commit, transaction -> handler.extract(index, resource, amount, transaction));
    }

    public static <R extends Resource> int extract(ResourceHandler<R> handler, R resource, int amount, boolean commit) {
        return run(commit, transaction -> handler.extract(resource, amount, transaction));
    }

    public static <R extends Resource> int insert(ResourceHandler<R> handler, int index, R resource, int amount, boolean commit) {
        return run(commit, transaction -> handler.insert(index, resource, amount, transaction));
    }

    public static <R extends Resource> int insert(ResourceHandler<R> handler, R resource, int amount, boolean commit) {
        return run(commit, transaction -> handler.insert(resource, amount, transaction));
    }

    private static int run(boolean commit, ToIntFunction<TransactionContext> operation) {
        try (var transaction = Transaction.openRoot()) {
            int result = operation.applyAsInt(transaction);
            if (commit) transaction.commit();
            return result;
        }
    }
}
