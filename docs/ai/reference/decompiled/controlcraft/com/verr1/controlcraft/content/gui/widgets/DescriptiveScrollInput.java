/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.element.ScreenElement
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.gui.widgets;

import com.simibubi.create.foundation.gui.element.ScreenElement;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.gui.layouts.api.ComponentLike;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.widgets.IconSelectionScrollInput;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class DescriptiveScrollInput<T extends Enum<?>>
extends IconSelectionScrollInput {
    private final ArrayList<T> values = new ArrayList();
    private Consumer<T> valueCalling;

    public DescriptiveScrollInput(SizedScreenElement icon, Class<T> clazz) {
        super(icon);
        this.valueCalling = it -> {};
        this.values.addAll(Arrays.asList((Enum[])clazz.getEnumConstants()));
        this.lateInit();
    }

    public DescriptiveScrollInput(SizedScreenElement icon, SizedScreenElement hovered, Class<T> clazz) {
        super(icon, hovered);
        this.valueCalling = it -> {};
        this.values.addAll(Arrays.asList((Enum[])clazz.getEnumConstants()));
        this.lateInit();
    }

    public DescriptiveScrollInput(int xIn, int yIn, int widthIn, int heightIn, ScreenElement icon, Class<T> clazz) {
        super(xIn, yIn, widthIn, heightIn, icon);
        this.valueCalling = it -> {};
        this.values.addAll(Arrays.asList((Enum[])clazz.getEnumConstants()));
        this.lateInit();
    }

    public DescriptiveScrollInput(int xIn, int yIn, int widthIn, int heightIn, ScreenElement icon, @NotNull T[] provided) {
        super(xIn, yIn, widthIn, heightIn, icon);
        this.valueCalling = it -> {};
        this.values.addAll(Arrays.asList(provided));
        this.lateInit();
    }

    public DescriptiveScrollInput(SizedScreenElement icon, @NotNull T[] provided) {
        super(0, 0, icon.width(), icon.height(), icon);
        this.valueCalling = it -> {};
        this.values.addAll(Arrays.asList(provided));
        this.lateInit();
    }

    public DescriptiveScrollInput(SizedScreenElement icon, SizedScreenElement hovered, @NotNull T[] provided) {
        super(icon, hovered);
        this.valueCalling = it -> {};
        this.values.addAll(Arrays.asList(provided));
        this.lateInit();
    }

    public DescriptiveScrollInput(int xIn, int yIn, int widthIn, int heightIn, ScreenElement icon) {
        super(xIn, yIn, widthIn, heightIn, icon);
        this.valueCalling = it -> {};
    }

    public DescriptiveScrollInput(SizedScreenElement icon, SizedScreenElement hovered) {
        super(icon, hovered);
        this.valueCalling = it -> {};
    }

    public DescriptiveScrollInput<T> withValues(T[] provided) {
        this.values.clear();
        this.values.addAll(Arrays.asList(provided));
        this.lateInit();
        return this;
    }

    private void lateInit() {
        this.withDescriptions(Optional.of(this.values).filter(l -> !l.isEmpty()).map(aliases -> ((Descriptive)((Object)((Enum)aliases.get(0)))).overall()).orElse(List.of())).withOptionDescriptions(i -> Optional.of(i).filter(j -> j >= 0 && j < this.values.size()).map(j -> ((Descriptive)((Object)((Enum)this.values.get((int)j)))).specific()).orElseGet(List::of)).forOptions(this.values.stream().map(rec$ -> ((ComponentLike)rec$).asComponent()).toList()).withRange(0, this.values.size());
    }

    public List<T> values() {
        return this.values;
    }

    @Nullable
    public T valueOfOption() {
        return (T)((Enum)Optional.of(this.getState()).filter(it -> it >= 0 && it < this.values.size()).map(this.values::get).orElse(null));
    }

    public DescriptiveScrollInput<T> valueCalling(Consumer<T> valueCalling) {
        this.valueCalling = valueCalling;
        return this;
    }

    public void onChanged() {
        super.onChanged();
        this.valueCalling.accept(this.valueOfOption());
    }

    public void setToValue(T value) {
        try {
            this.setState(this.values.indexOf(value));
            this.onChanged();
        }
        catch (IndexOutOfBoundsException e) {
            ControlCraft.LOGGER.error("enum value \"{}\" is not in the scope of options !!", value);
            ControlCraft.LOGGER.error("available options are: {}", (Object)this.printValues());
        }
    }

    public void setToValueOnly(T value) {
        try {
            this.setState(this.values.indexOf(value));
        }
        catch (IndexOutOfBoundsException e) {
            ControlCraft.LOGGER.error("enum value \"{}\" is not in the scope of options !!", value);
            ControlCraft.LOGGER.error("available options are: {}", (Object)this.printValues());
        }
    }

    private String printValues() {
        AtomicReference<String> avails = new AtomicReference<String>("");
        this.values.stream().map(v -> v.name()).forEach(s -> avails.set((String)avails.get() + ", " + s));
        return avails.get();
    }
}

