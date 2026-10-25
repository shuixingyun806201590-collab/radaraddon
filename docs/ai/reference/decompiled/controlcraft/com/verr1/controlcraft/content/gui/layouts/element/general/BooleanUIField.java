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
import com.verr1.controlcraft.content.gui.widgets.SmallCheckbox;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class BooleanUIField
extends TypedUIPort<Boolean>
implements TitleLabelProvider {
    private final FormattedLabel title;
    private final SmallCheckbox field;
    private boolean inverted = false;

    public BooleanUIField(BlockPos boundPos, NetworkKey key, LabelProvider titleText) {
        super(boundPos, key, Boolean.class, false);
        this.title = titleText.toDescriptiveLabel();
        this.field = new SmallCheckbox(0, 0, 60, 10, (Component)Component.m_237113_((String)""), false);
    }

    public BooleanUIField inverted() {
        this.inverted = true;
        return this;
    }

    @Override
    public void initLayout(GridLayout gridLayout) {
        gridLayout.m_264379_((LayoutElement)this.title, 0, 0);
        gridLayout.m_264379_((LayoutElement)this.field, 0, 1);
        gridLayout.m_267750_(4);
    }

    public Label getLabel() {
        return this.title;
    }

    public SmallCheckbox getField() {
        return this.field;
    }

    @Override
    public Boolean readGUI() {
        return this.inverted ^ this.field.selected();
    }

    @Override
    public void writeGUI(Boolean value) {
        this.field.setSelected(this.inverted ^ value);
    }

    @Override
    public Label title() {
        return this.title;
    }
}

