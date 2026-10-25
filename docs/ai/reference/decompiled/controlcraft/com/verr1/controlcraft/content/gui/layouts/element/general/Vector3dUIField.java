/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.widget.Label
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Font
 *  net.minecraft.client.gui.components.EditBox
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 *  org.joml.Vector3d
 */
package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.ParseUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.joml.Vector3d;

public class Vector3dUIField
extends TypedUIPort<Vector3d>
implements TitleLabelProvider {
    Label title;
    Label xLabel = new Label(0, 0, (Component)Component.m_237113_((String)"x"));
    Label yLabel = new Label(0, 0, (Component)Component.m_237113_((String)"y"));
    Label zLabel = new Label(0, 0, (Component)Component.m_237113_((String)"z"));
    EditBox xField;
    EditBox yField;
    EditBox zField;

    public Vector3dUIField(BlockPos boundPos, NetworkKey key, LabelProvider titleText, int fieldLength) {
        super(boundPos, key, Vector3d.class, new Vector3d());
        this.title = titleText.toDescriptiveLabel();
        Font font = Minecraft.m_91087_().f_91062_;
        this.xLabel.text = Component.m_237113_((String)"x");
        this.yLabel.text = Component.m_237113_((String)"y");
        this.zLabel.text = Component.m_237113_((String)"z");
        this.xField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        this.yField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        this.zField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        layoutToFill.m_264379_((LayoutElement)this.title, 0, 0);
        layoutToFill.m_264379_((LayoutElement)this.xLabel, 0, 1);
        layoutToFill.m_264379_((LayoutElement)this.xField, 0, 2);
        layoutToFill.m_264379_((LayoutElement)this.yLabel, 0, 3);
        layoutToFill.m_264379_((LayoutElement)this.yField, 0, 4);
        layoutToFill.m_264379_((LayoutElement)this.zLabel, 0, 5);
        layoutToFill.m_264379_((LayoutElement)this.zField, 0, 6);
        layoutToFill.m_267750_(4).m_267749_(4);
    }

    @Override
    public Vector3d readGUI() {
        return new Vector3d(ParseUtils.tryParseDouble(this.xField.m_94155_()), ParseUtils.tryParseDouble(this.yField.m_94155_()), ParseUtils.tryParseDouble(this.zField.m_94155_()));
    }

    @Override
    public void writeGUI(Vector3d value) {
        this.xField.m_94144_("" + value.x());
        this.yField.m_94144_("" + value.y());
        this.zField.m_94144_("" + value.z());
    }

    @Override
    public Label title() {
        return this.title;
    }
}

