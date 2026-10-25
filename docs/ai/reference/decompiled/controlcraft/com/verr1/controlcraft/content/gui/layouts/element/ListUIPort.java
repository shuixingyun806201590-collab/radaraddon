/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;

public abstract class ListUIPort<V, T>
extends TypedUIPort<T> {
    final Function<T, List<V>> extractor;
    final Function<List<V>, T> restorer;

    public ListUIPort(BlockPos boundPos, NetworkKey key, Class<T> listHolderType, T defaultValue, Function<T, List<V>> extractor, Function<List<V>, T> restorer) {
        super(boundPos, key, listHolderType, defaultValue);
        this.extractor = extractor;
        this.restorer = restorer;
    }

    @Override
    public final T readGUI() {
        return this.restorer.apply(this.readList());
    }

    @Override
    public final void writeGUI(T value) {
        this.writeList(this.extractor.apply(value));
    }

    protected abstract List<V> readList();

    protected abstract void writeList(List<V> var1);
}

