/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.widget.Label
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.FormattedText
 */
package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.ComponentLike;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.widgets.DescriptiveScrollInput;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;

public class OptionUIField<T extends Enum<?>>
extends TypedUIPort<T>
implements TitleLabelProvider {
    FormattedLabel title;
    FormattedLabel value = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"LLLLL"));
    DescriptiveScrollInput<T> options;
    List<SwitchListener<T>> onOptionSwitch = new ArrayList<SwitchListener<T>>();

    public OptionUIField(BlockPos boundPos, NetworkKey key, Class<T> clazz, LabelProvider titleText) {
        super(boundPos, key, clazz, (Enum)OptionUIField.tryGetDefault(clazz));
        this.options = new DescriptiveScrollInput<T>((SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, (SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, clazz);
        this.title = titleText.toDescriptiveLabel();
        this.lateInit();
    }

    public OptionUIField(BlockPos boundPos, NetworkKey key, Class<T> clazz, T[] scope, LabelProvider titleText) {
        super(boundPos, key, clazz, (Enum)OptionUIField.tryGetDefault(clazz));
        this.options = new DescriptiveScrollInput<T>((SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, (SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, clazz);
        this.options.withValues((Enum[])scope);
        this.title = titleText.toDescriptiveLabel();
        this.lateInit();
    }

    private static <T> T tryGetDefault(Class<T> clazz) {
        try {
            return clazz.getEnumConstants()[0];
        }
        catch (IndexOutOfBoundsException e) {
            ControlCraft.LOGGER.error("class: {} does not contain any enum constant !!!", (Object)clazz.getName());
            return null;
        }
    }

    public OptionUIField<T> onOptionSwitch(SwitchListener<T> listener) {
        this.onOptionSwitch.add(listener);
        return this;
    }

    public FormattedLabel valueLabel() {
        return this.value;
    }

    protected void lateInit() {
        this.options.valueCalling(it -> {
            Optional.of(it).map(rec$ -> ((ComponentLike)rec$).asComponent()).map(c -> c.m_6881_().m_130938_(Converter::optionStyle)).ifPresent(this.value::setTextOnly);
            this.onOptionSwitch.forEach(o -> o.onSwitch(this, it));
        });
        this.setMaxLength();
    }

    public FormattedLabel value() {
        return this.value;
    }

    public DescriptiveScrollInput<T> options() {
        return this.options;
    }

    public void setMaxLength() {
        AtomicInteger maxLen = new AtomicInteger(0);
        this.options.values().stream().map(rec$ -> ((ComponentLike)rec$).asComponent()).forEach(c -> {
            int len = Minecraft.m_91087_().f_91062_.m_92852_((FormattedText)c);
            if (len > maxLen.get()) {
                maxLen.set(len);
            }
        });
        this.setMaxLength(maxLen.get());
    }

    public void setMaxLength(int length) {
        this.value.m_93674_(length);
    }

    private T valueOfOption() {
        return this.options.valueOfOption();
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        layoutToFill.m_264379_((LayoutElement)this.title, 0, 0);
        layoutToFill.m_264379_((LayoutElement)this.value, 0, 1);
        layoutToFill.m_264379_(this.options, 0, 2);
        layoutToFill.m_267749_(3);
    }

    @Override
    public T readGUI() {
        return this.valueOfOption();
    }

    @Override
    public void writeGUI(T value) {
        this.options.setToValue(value);
    }

    @Override
    public Label title() {
        return this.title;
    }

    @Override
    public Label[] titles() {
        return new Label[]{this.title, this.value};
    }

    @FunctionalInterface
    public static interface SwitchListener<T> {
        public void onSwitch(OptionUIField<?> var1, T var2);
    }
}

