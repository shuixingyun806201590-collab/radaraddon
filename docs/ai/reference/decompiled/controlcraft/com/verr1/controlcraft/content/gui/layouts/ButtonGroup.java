/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.gui.components.AbstractButton
 */
package com.verr1.controlcraft.content.gui.layouts;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.gui.components.AbstractButton;

public class ButtonGroup<T extends AbstractButton> {
    private final List<T> buttons = new ArrayList<T>();

    public ButtonGroup<T> reset() {
        this.buttons.clear();
        return this;
    }

    public ButtonGroup<T> withButton(T button) {
        this.buttons.add(button);
        return this;
    }

    public ButtonGroup<T> withButtons(T[] buttons) {
        this.buttons.addAll(Arrays.asList(buttons));
        return this;
    }

    public void visitExcept(Predicate<T> filter, Consumer<T> callback) {
        this.buttons.stream().filter(filter).forEach(callback);
    }
}

