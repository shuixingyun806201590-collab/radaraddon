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
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.ISerializableSchedule;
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

public class SpatialScheduleUIField
extends TypedUIPort<CompoundTag>
implements ISerializableSchedule,
TitleLabelProvider {
    PID qpid = new PID(0.0, 0.0, 0.0);
    PID ppid = new PID(0.0, 0.0, 0.0);
    FormattedLabel title = UIContents.PID_CONTROLLER.convertTo(Converter::viewStyle).toDescriptiveLabel();
    FormattedLabel qTitle = UIContents.QPID_CONTROLLER.convertTo(Converter::viewStyle).toDescriptiveLabel();
    FormattedLabel qpLabel = SlotType.P.convertTo(Converter::pidStyle).toDescriptiveLabel();
    FormattedLabel qiLabel = SlotType.I.convertTo(Converter::pidStyle).toDescriptiveLabel();
    FormattedLabel qdLabel = SlotType.D.convertTo(Converter::pidStyle).toDescriptiveLabel();
    EditBox qpField;
    EditBox qiField;
    EditBox qdField;
    FormattedLabel pTitle = UIContents.PPID_CONTROLLER.convertTo(Converter::viewStyle).toDescriptiveLabel();
    FormattedLabel ppLabel = SlotType.P.convertTo(Converter::pidStyle).toDescriptiveLabel();
    FormattedLabel piLabel = SlotType.I.convertTo(Converter::pidStyle).toDescriptiveLabel();
    FormattedLabel pdLabel = SlotType.D.convertTo(Converter::pidStyle).toDescriptiveLabel();
    EditBox ppField;
    EditBox piField;
    EditBox pdField;

    public SpatialScheduleUIField(BlockPos boundPos, int fieldLength) {
        super(boundPos, ISerializableSchedule.SCHEDULE, CompoundTag.class, new CompoundTag());
        Font font = Minecraft.m_91087_().f_91062_;
        this.ppField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        this.piField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        this.pdField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        this.qpField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        this.qiField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        this.qdField = new EditBox(font, 0, 0, fieldLength, 10, (Component)Component.m_237113_((String)""));
        Converter.alignLabel(this.titles());
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        layoutToFill.m_264188_((LayoutElement)this.title, 0, 0, 1, 5);
        layoutToFill.m_264188_((LayoutElement)this.qTitle, 1, 0, 1, 5);
        layoutToFill.m_264379_((LayoutElement)this.qpLabel, 2, 0);
        layoutToFill.m_264379_((LayoutElement)this.qpField, 2, 1);
        layoutToFill.m_264379_((LayoutElement)this.qiLabel, 2, 2);
        layoutToFill.m_264379_((LayoutElement)this.qiField, 2, 3);
        layoutToFill.m_264379_((LayoutElement)this.qdLabel, 2, 4);
        layoutToFill.m_264379_((LayoutElement)this.qdField, 2, 5);
        layoutToFill.m_264188_((LayoutElement)this.pTitle, 3, 0, 1, 5);
        layoutToFill.m_264379_((LayoutElement)this.ppLabel, 4, 0);
        layoutToFill.m_264379_((LayoutElement)this.ppField, 4, 1);
        layoutToFill.m_264379_((LayoutElement)this.piLabel, 4, 2);
        layoutToFill.m_264379_((LayoutElement)this.piField, 4, 3);
        layoutToFill.m_264379_((LayoutElement)this.pdLabel, 4, 4);
        layoutToFill.m_264379_((LayoutElement)this.pdField, 4, 5);
        layoutToFill.m_267750_(4).m_267749_(4);
    }

    @Override
    public CompoundTag readGUI() {
        this.PPID(new PID(ParseUtils.tryParseDouble(this.ppField.m_94155_()), ParseUtils.tryParseDouble(this.piField.m_94155_()), ParseUtils.tryParseDouble(this.pdField.m_94155_())));
        this.QPID(new PID(ParseUtils.tryParseDouble(this.qpField.m_94155_()), ParseUtils.tryParseDouble(this.qiField.m_94155_()), ParseUtils.tryParseDouble(this.qdField.m_94155_())));
        return ISerializableSchedule.super.serialize();
    }

    @Override
    public void writeGUI(CompoundTag value) {
        ISerializableSchedule.super.deserialize(value);
        this.qpField.m_94144_("" + this.QPID().p());
        this.qiField.m_94144_("" + this.QPID().i());
        this.qdField.m_94144_("" + this.QPID().d());
        this.ppField.m_94144_("" + this.PPID().p());
        this.piField.m_94144_("" + this.PPID().i());
        this.pdField.m_94144_("" + this.PPID().d());
    }

    @Override
    public Label title() {
        return this.title;
    }

    @Override
    public PID QPID() {
        return this.qpid;
    }

    @Override
    public PID PPID() {
        return this.ppid;
    }

    @Override
    public void QPID(PID pid) {
        this.qpid = pid;
    }

    @Override
    public void PPID(PID pid) {
        this.ppid = pid;
    }

    @Override
    public Label[] titles() {
        return new Label[]{this.qdLabel, this.qiLabel, this.qpLabel, this.pdLabel, this.piLabel, this.ppLabel};
    }

    public EditBox qpField() {
        return this.qpField;
    }

    public EditBox qiField() {
        return this.qiField;
    }

    public EditBox qdField() {
        return this.qdField;
    }

    public EditBox ppField() {
        return this.ppField;
    }

    public EditBox piField() {
        return this.piField;
    }

    public EditBox pdField() {
        return this.pdField;
    }
}

