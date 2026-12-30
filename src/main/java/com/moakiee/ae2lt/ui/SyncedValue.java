package com.moakiee.ae2lt.ui;

import com.lowdragmc.lowdraglib2.gui.sync.bindings.impl.DataBindingBuilder;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.BindableValue;
import java.util.function.Supplier;

/**
 * A machine value shown by a native LDLib UI. On the server {@link #get()} reads the live source; on the
 * client it returns the last value LDLib synchronised, so one lambda can describe a gauge or tooltip for both
 * sides. The backing element is hidden but must be added to the UI tree so LDLib binds it.
 */
public final class SyncedValue<T> {
    private final BindableValue<T> element;
    private final Supplier<T> source;
    private final boolean serverSide;

    private SyncedValue(boolean serverSide, T clientInitial, Supplier<T> source, DataBindingBuilder<T> binding) {
        this.serverSide = serverSide;
        this.source = source;
        this.element = new BindableValue<>(clientInitial);
        this.element.bind(binding.build());
        this.element.setDisplay(false);
    }

    public static SyncedValue<Long> ofLong(boolean serverSide, Supplier<Long> source) {
        return new SyncedValue<>(serverSide, 0L, source, DataBindingBuilder.longValS2C(source));
    }

    public static SyncedValue<Integer> ofInt(boolean serverSide, Supplier<Integer> source) {
        return new SyncedValue<>(serverSide, 0, source, DataBindingBuilder.intValS2C(source));
    }

    public static SyncedValue<Boolean> ofBoolean(boolean serverSide, Supplier<Boolean> source) {
        return new SyncedValue<>(serverSide, Boolean.FALSE, source, DataBindingBuilder.boolS2C(source));
    }

    public static SyncedValue<Double> ofDouble(boolean serverSide, Supplier<Double> source) {
        return new SyncedValue<>(serverSide, 0.0D, source, DataBindingBuilder.doubleValS2C(source));
    }

    /** A tag synchronised whole whenever it changes; the supplier must return a fresh tag each call. */
    public static SyncedValue<net.minecraft.nbt.Tag> ofTag(boolean serverSide,
            Supplier<net.minecraft.nbt.Tag> source) {
        return new SyncedValue<>(serverSide, new net.minecraft.nbt.CompoundTag(), source,
                DataBindingBuilder.tagS2C(source));
    }

    public T get() {
        return serverSide ? source.get() : element.getValue();
    }

    public UIElement element() {
        return element;
    }
}
