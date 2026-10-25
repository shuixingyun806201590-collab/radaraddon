/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 */
package com.verr1.controlcraft.foundation.redstone;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.DirectSlotControl;
import com.verr1.controlcraft.foundation.redstone.DirectSlotGroup;
import com.verr1.controlcraft.foundation.redstone.RemoteSlotControl;
import com.verr1.controlcraft.foundation.type.descriptive.GroupPolicy;
import com.verr1.controlcraft.foundation.type.descriptive.LerpType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public class RemoteReceiver {
    private final List<RemoteSlotControl> flat = new ArrayList<RemoteSlotControl>();
    private int validSize = 0;
    Map<Integer, GroupPolicy> policyMap = new HashMap<Integer, GroupPolicy>();
    Map<Integer, LerpType> lerpMap = new HashMap<Integer, LerpType>();

    public RemoteReceiver() {
        for (int i = 0; i < 16; ++i) {
            this.flat.add(new RemoteSlotControl());
        }
    }

    public RemoteSlotControl get(int index) {
        return this.flat.get(index);
    }

    public int validSize() {
        return this.validSize;
    }

    public void adjustTo(DirectReceiver direct) {
        int i;
        int index = 0;
        for (i = 0; i < direct.groups.size(); ++i) {
            DirectSlotGroup group = direct.groups.get(i);
            this.lerpMap.put(i, group.lerpType);
            this.policyMap.put(i, group.policy);
            for (int j = 0; j < group.controls.size(); ++j) {
                DirectSlotControl control = group.controls.get(j);
                if (index >= this.flat.size()) {
                    ControlCraft.LOGGER.error("RemoteReceiver flat size is not enough");
                    return;
                }
                RemoteSlotControl remote = this.flat.get(index);
                ++index;
                remote.groupId = i;
                remote.mutableField = group.field;
                remote.type = control.type();
                remote.suggestedMinMax = control.suggestedMinMax;
            }
        }
        this.validSize = index;
        for (i = index; i < this.flat.size(); ++i) {
            this.flat.get((int)i).groupId = -1;
            this.flat.get(i).reset();
        }
    }

    public void reset() {
        for (RemoteSlotControl remoteSlotControl : this.flat) {
            remoteSlotControl.reset();
        }
    }

    public void accept(double signal, int index) {
        RemoteSlotControl control = this.flat.get(index);
        control.store(this.lerpMap.getOrDefault((Object)Integer.valueOf((int)control.groupId), (LerpType)LerpType.LINEAR).interpolate.apply(signal / 15.0));
        int groupId = control.groupId;
        List<Double> all = this.flat.stream().filter(t -> t.groupId == groupId).filter(t -> t.enabled).map(RemoteSlotControl::latestValue).toList();
        double thisValue = control.latestValue();
        if (control.mutableField == null) {
            return;
        }
        control.mutableField.apply(this.policyMap.getOrDefault((Object)Integer.valueOf((int)groupId), (GroupPolicy)GroupPolicy.EXCLUSIVE).mapping.apply(all, thisValue));
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128405_("size", this.flat.size());
        for (int i = 0; i < this.flat.size(); ++i) {
            CompoundTag controlTag = this.flat.get(i).serialize();
            tag.m_128365_("control_" + i, (Tag)controlTag);
        }
        return tag;
    }

    public void deserialize(CompoundTag tag) {
        int i;
        int size = tag.m_128451_("size");
        for (i = 0; i < size; ++i) {
            CompoundTag controlTag = tag.m_128469_("control_" + i);
            this.flat.get(i).deserialize(controlTag);
        }
        for (i = size; i < this.flat.size(); ++i) {
            this.flat.get((int)i).groupId = -1;
            this.flat.get(i).reset();
        }
    }
}

