/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 */
package com.verr1.controlcraft.foundation.redstone;

import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.redstone.DirectSlotControl;
import com.verr1.controlcraft.foundation.type.descriptive.GroupPolicy;
import com.verr1.controlcraft.foundation.type.descriptive.LerpType;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public class DirectSlotGroup {
    final NumericField field;
    int validSize;
    private SlotType type;
    final List<DirectSlotControl> controls = new ArrayList<DirectSlotControl>();
    final List<DirectSlotControl> view = Collections.unmodifiableList(this.controls);
    LerpType lerpType = LerpType.LINEAR;
    GroupPolicy policy = GroupPolicy.EXCLUSIVE;

    public GroupPolicy policy() {
        return this.policy;
    }

    public LerpType lerpType() {
        return this.lerpType;
    }

    public void setPolicy(GroupPolicy policy) {
        this.policy = policy;
    }

    public void setLerpType(LerpType lerpType) {
        this.lerpType = lerpType;
    }

    public List<DirectSlotControl> view() {
        return this.view;
    }

    public NumericField field() {
        return this.field;
    }

    public SlotType type() {
        return this.type;
    }

    public DirectSlotGroup(NumericField field, SlotType mainType, List<DirectSlotControl> controls) {
        this.field = field;
        this.type = mainType;
        this.controls.addAll(controls);
        this.validSize = controls.size();
    }

    public DirectSlotGroup(NumericField field, SlotType mainType, List<DirectSlotControl> controls, int validSize) {
        if (validSize > controls.size()) {
            throw new IllegalArgumentException("validSize cannot be greater than controls size");
        }
        this.field = field;
        this.type = mainType;
        this.controls.addAll(controls);
        this.validSize = validSize;
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        for (int i = 0; i < this.controls.size(); ++i) {
            CompoundTag controlTag = this.controls.get(i).serialize();
            tag.m_128365_("control_" + i, (Tag)controlTag);
        }
        tag.m_128405_("size", this.controls.size());
        tag.m_128405_("validSize", this.validSize);
        tag.m_128365_("policy", (Tag)SerializeUtils.ofEnum(GroupPolicy.class).serialize(this.policy));
        tag.m_128365_("type", (Tag)SerializeUtils.ofEnum(SlotType.class).serialize(this.type));
        tag.m_128365_("lerp", (Tag)SerializeUtils.ofEnum(LerpType.class).serialize(this.lerpType));
        return tag;
    }

    public void deserialize(CompoundTag tag) {
        for (int i = 0; i < this.controls.size(); ++i) {
            CompoundTag controlTag = tag.m_128469_("control_" + i);
            this.controls.get(i).deserialize(controlTag);
        }
        this.policy = SerializeUtils.ofEnum(GroupPolicy.class).deserialize(tag.m_128469_("policy"));
        this.type = SerializeUtils.ofEnum(SlotType.class).deserialize(tag.m_128469_("type"));
        this.lerpType = SerializeUtils.ofEnum(LerpType.class).deserialize(tag.m_128469_("lerp"));
        this.validSize = SerializeUtils.INT.deserialize(tag.m_128469_("validSize"));
    }

    public void deserializeClientView(CompoundTag tag) {
        this.controls.clear();
        int size = tag.m_128451_("size");
        this.validSize = SerializeUtils.INT.deserialize(tag.m_128469_("validSize"));
        this.policy = SerializeUtils.ofEnum(GroupPolicy.class).deserialize(tag.m_128469_("policy"));
        this.type = SerializeUtils.ofEnum(SlotType.class).deserialize(tag.m_128469_("type"));
        this.lerpType = SerializeUtils.ofEnum(LerpType.class).deserialize(tag.m_128469_("lerp"));
        for (int i = 0; i < size; ++i) {
            CompoundTag controlTag = tag.m_128469_("control_" + i);
            this.controls.add(new DirectSlotControl(this.type));
            this.controls.get(i).deserialize(controlTag);
        }
    }
}

