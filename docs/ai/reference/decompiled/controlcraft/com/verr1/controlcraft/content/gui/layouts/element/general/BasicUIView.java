/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.widget.Label
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.function.Function;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class BasicUIView<T>
extends TypedUIPort<T>
implements TitleLabelProvider {
    FormattedLabel title;
    FormattedLabel view = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)""));
    protected final Function<T, Component> parseIn;
    protected final Function<Component, T> parseOut;

    public BasicUIView(BlockPos boundPos, NetworkKey key, Class<T> dataType, T defaultValue, LabelProvider label, Function<T, Component> parseIn, Function<Component, T> parseOut) {
        super(boundPos, key, dataType, defaultValue);
        this.title = label.toDescriptiveLabel();
        this.parseIn = parseIn;
        this.parseOut = parseOut;
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        layoutToFill.m_264379_((LayoutElement)this.title, 0, 0);
        layoutToFill.m_264379_((LayoutElement)this.view, 0, 1);
        layoutToFill.m_267749_(4);
    }

    @Override
    public void onScreenTick() {
        this.readToLayout();
    }

    @Override
    public T readGUI() {
        return null;
    }

    @Override
    public void writeGUI(T value) {
        this.view.setText(this.parseIn.apply(value));
    }

    @Override
    public Label title() {
        return this.title;
    }
}

