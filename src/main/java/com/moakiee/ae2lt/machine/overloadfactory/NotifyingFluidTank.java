package com.moakiee.ae2lt.machine.overloadfactory;

import java.util.Objects;
import java.util.function.Predicate;

import com.moakiee.ae2lt.util.LegacyTransferBridge.FluidTanks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** A single transactional machine tank; existing worlds retain the nested Fluid payload. */
public final class NotifyingFluidTank extends FluidStacksResourceHandler implements FluidTanks {
    private final Predicate<FluidStack> validator;
    private final Runnable changeListener;

    public NotifyingFluidTank(int capacity, Runnable changeListener) {
        this(capacity, stack -> true, changeListener);
    }

    public NotifyingFluidTank(int capacity, Predicate<FluidStack> validator, Runnable changeListener) {
        super(1, capacity);
        this.validator = Objects.requireNonNull(validator);
        this.changeListener = Objects.requireNonNull(changeListener);
    }

    public int getTanks() { return size(); }
    public int getCapacity() { return capacity; }
    public int getTankCapacity(int index) { return capacity; }
    public FluidStack getFluid() { return stacks.getFirst(); }
    public FluidStack getFluidInTank(int index) { return stacks.get(index); }
    public int getFluidAmount() { return getFluid().getAmount(); }
    public boolean isEmpty() { return getFluid().isEmpty(); }
    public boolean isFluidValid(FluidStack fluid) { return validator.test(fluid); }
    public boolean isFluidValid(int index, FluidStack fluid) { return index == 0 && validator.test(fluid); }
    @Override public boolean isValid(int index, FluidResource resource) {
        return !resource.isEmpty() && isFluidValid(index, resource.toStack(1));
    }
    public int fill(FluidStack fluid, FluidAction action) {
        if (fluid.isEmpty()) return 0;
        try (var tx = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            int moved = insert(0, FluidResource.of(fluid), fluid.getAmount(), tx);
            if (action.execute()) tx.commit();
            return moved;
        }
    }
    public FluidStack drain(int amount, FluidAction action) {
        return amount <= 0 ? FluidStack.EMPTY : drain(getFluid().copyWithAmount(amount), action);
    }
    public FluidStack drain(FluidStack fluid, FluidAction action) {
        if (fluid.isEmpty()) return FluidStack.EMPTY;
        try (var tx = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            int moved = extract(0, FluidResource.of(fluid), fluid.getAmount(), tx);
            if (action.execute()) tx.commit();
            return moved == 0 ? FluidStack.EMPTY : fluid.copyWithAmount(moved);
        }
    }
    public void setFluid(FluidStack fluid) { set(0, FluidResource.of(fluid), fluid.getAmount()); }
    @Override protected void onContentsChanged(int index, FluidStack previous) { changeListener.run(); }
    @Override public void serialize(ValueOutput out) {
        if (!isEmpty()) out.store("Fluid", FluidStack.CODEC, getFluid());
    }
    @Override public void deserialize(ValueInput in) {
        stacks.set(0, in.read("Fluid", FluidStack.CODEC).orElse(FluidStack.EMPTY));
    }
}
