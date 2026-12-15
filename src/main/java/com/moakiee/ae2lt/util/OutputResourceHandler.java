package com.moakiee.ae2lt.util;

import java.util.function.Supplier;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.resource.Resource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** Filters a live sided capability while retaining its transaction and permission checks. */
public abstract class OutputResourceHandler<R extends Resource> implements ResourceHandler<R> {
    private final Supplier<? extends ResourceHandler<R>> handler;
    private final R empty;

    protected OutputResourceHandler(Supplier<? extends ResourceHandler<R>> handler, R empty) {
        this.handler = handler;
        this.empty = empty;
    }

    protected abstract boolean isOutput(ResourceHandler<R> current, int index);

    private boolean allowed(ResourceHandler<R> current, int index) {
        return current != null && index >= 0 && index < current.size() && isOutput(current, index);
    }

    @Override public int size() {
        var current = handler.get();
        return current == null ? 0 : current.size();
    }

    @Override public R getResource(int index) {
        var current = handler.get();
        return allowed(current, index) ? current.getResource(index) : empty;
    }

    @Override public long getAmountAsLong(int index) {
        var current = handler.get();
        return allowed(current, index) ? current.getAmountAsLong(index) : 0;
    }

    @Override public long getCapacityAsLong(int index, R resource) {
        var current = handler.get();
        return allowed(current, index) ? current.getCapacityAsLong(index, resource) : 0;
    }

    @Override public boolean isValid(int index, R resource) {
        var current = handler.get();
        return allowed(current, index) && current.isValid(index, resource);
    }

    @Override public int insert(int index, R resource, int amount, TransactionContext transaction) {
        var current = handler.get();
        return allowed(current, index) ? current.insert(index, resource, amount, transaction) : 0;
    }

    @Override public int extract(int index, R resource, int amount, TransactionContext transaction) {
        var current = handler.get();
        return allowed(current, index) ? current.extract(index, resource, amount, transaction) : 0;
    }
}
