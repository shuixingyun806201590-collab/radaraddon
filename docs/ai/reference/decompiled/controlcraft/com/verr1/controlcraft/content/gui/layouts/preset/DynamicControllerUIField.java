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
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.content.gui.layouts.preset;

import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.ISerializableDynamicController;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.data.control.PID;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.utils.ParseUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

public class DynamicControllerUIField
extends TypedUIPort<CompoundTag>
implements ISerializableDynamicController,
TitleLabelProvider {
    FormattedLabel title = Converter.convert(UIContents.PID_CONTROLLER, Converter::viewStyle).toDescriptiveLabel();
    FormattedLabel pLabel = Converter.convert(SlotType.P, Converter::pidStyle).toDescriptiveLabel();
    FormattedLabel iLabel = Converter.convert(SlotType.I, Converter::pidStyle).toDescriptiveLabel();
    FormattedLabel dLabel = Converter.convert(SlotType.D, Converter::pidStyle).toDescriptiveLabel();
    EditBox pField;
    EditBox iField;
    EditBox dField;
    PID pid = PID.EMPTY;

    public DynamicControllerUIField(BlockPos boundPos, int fieldLength) {
        super(boundPos, SharedKeys.CONTROLLER, CompoundTag.class, new CompoundTag());
        Font font = Minecraft.m_91087_().f_91062_;
        this.pField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        this.iField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        this.dField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        Converter.alignLabel(this.titles());
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        layoutToFill.m_264188_((LayoutElement)this.title, 0, 0, 1, 5);
        layoutToFill.m_264379_((LayoutElement)this.pLabel, 1, 0);
        layoutToFill.m_264379_((LayoutElement)this.pField, 1, 1);
        layoutToFill.m_264379_((LayoutElement)this.iLabel, 2, 0);
        layoutToFill.m_264379_((LayoutElement)this.iField, 2, 1);
        layoutToFill.m_264379_((LayoutElement)this.dLabel, 3, 0);
        layoutToFill.m_264379_((LayoutElement)this.dField, 3, 1);
        layoutToFill.m_267750_(4).m_267749_(2);
    }

    @Override
    public CompoundTag readGUI() {
        this.PID(new PID(ParseUtils.tryParseDouble(this.pField.m_94155_()), ParseUtils.tryParseDouble(this.iField.m_94155_()), ParseUtils.tryParseDouble(this.dField.m_94155_())));
        return ISerializableDynamicController.super.serialize();
    }

    @Override
    public void writeGUI(CompoundTag value) {
        ISerializableDynamicController.super.deserialize(value);
        this.pField.m_94144_("" + this.PID().p());
        this.iField.m_94144_("" + this.PID().i());
        this.dField.m_94144_("" + this.PID().d());
    }

    @Override
    public void PID(PID pid) {
        this.pid = pid;
    }

    @Override
    public PID PID() {
        return this.pid;
    }

    public void setPIDField(PID pid) {
        this.pField.m_94144_("" + pid.p());
        this.iField.m_94144_("" + pid.i());
        this.dField.m_94144_("" + pid.d());
    }

    @Override
    public Label title() {
        return this.title;
    }

    public EditBox pField() {
        return this.pField;
    }

    public EditBox iField() {
        return this.iField;
    }

    public EditBox dField() {
        return this.dField;
    }

    @Override
    public Label[] titles() {
        return new Label[]{this.pLabel, this.iLabel, this.dLabel};
    }
}

