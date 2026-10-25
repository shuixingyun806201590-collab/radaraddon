/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.element.ScreenElement
 *  net.minecraft.network.chat.Component
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.gui.widgets;

import com.simibubi.create.foundation.gui.element.ScreenElement;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.widgets.IconSelectionScrollInput;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public class ListSelectionScrollInput<T>
extends IconSelectionScrollInput {
    private final List<T> options = new ArrayList<T>();

    public ListSelectionScrollInput(int xIn, int yIn, int widthIn, int heightIn, ScreenElement icon) {
        super(xIn, yIn, widthIn, heightIn, icon);
    }

    public ListSelectionScrollInput(SizedScreenElement icon) {
        super(icon);
    }

    public ListSelectionScrollInput<T> forOptions(List<? extends T> options, Function<T, Component> toLabel) {
        super.forOptions(options.stream().map(toLabel).toList());
        this.options.clear();
        this.options.addAll(options);
        return this;
    }

    @NotNull
    public T currentOption() {
        int state = this.getState();
        if (state < 0 || state >= this.options.size()) {
            throw new IndexOutOfBoundsException("State " + state + " is out of bounds for options of size " + this.options.size());
        }
        return this.options.get(state);
    }

    @NotNull
    public Optional<T> currentOptionOpt() {
        int state = this.getState();
        if (state < 0 || state >= this.options.size()) {
            return Optional.empty();
        }
        return Optional.of(this.options.get(state));
    }
}

