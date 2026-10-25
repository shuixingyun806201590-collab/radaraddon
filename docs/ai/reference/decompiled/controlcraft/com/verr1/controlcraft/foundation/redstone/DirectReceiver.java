/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.Couple
 *  kotlin.Pair
 *  net.minecraft.ChatFormatting
 *  net.minecraft.core.Direction
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.chat.Component
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.foundation.redstone;

import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.redstone.DirectSlotControl;
import com.verr1.controlcraft.foundation.redstone.DirectSlotGroup;
import com.verr1.controlcraft.foundation.type.descriptive.MiscDescription;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import kotlin.Pair;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class DirectReceiver {
    final List<DirectSlotGroup> groups = new ArrayList<DirectSlotGroup>();
    final List<DirectSlotGroup> view = Collections.unmodifiableList(this.groups);

    public DirectReceiver register(NumericField field, InitContext ... initContexts) {
        SlotType main = initContexts[0].type.toMain();
        ArrayList<DirectSlotControl> controls = new ArrayList<DirectSlotControl>();
        Arrays.stream(initContexts).forEach(t -> controls.add(new DirectSlotControl(t.type()).suggest(t.suggest(), t.type().isBoolean())));
        this.groups.add(new DirectSlotGroup(field, main, controls));
        return this;
    }

    public DirectReceiver register(NumericField field, InitContext initContexts, int duplicate) {
        SlotType main = initContexts.type;
        ArrayList<DirectSlotControl> controls = new ArrayList<DirectSlotControl>();
        for (int i = 0; i < duplicate; ++i) {
            controls.add(new DirectSlotControl(initContexts.type()).suggest(initContexts.suggest(), initContexts.type().isBoolean()));
        }
        this.groups.add(new DirectSlotGroup(field, main, controls));
        return this;
    }

    public List<DirectSlotGroup> view() {
        return this.view;
    }

    public void accept(int signal, Direction direction) {
        ArrayList toUpdate = new ArrayList(this.groups.size());
        this.groups.forEach(g -> g.controls.stream().filter(c -> c.direction.test(direction)).forEach(c -> {
            c.store((double)signal / 15.0);
            toUpdate.add(new Pair(g, c));
        }));
        toUpdate.forEach(p -> this.update((DirectSlotGroup)p.getFirst(), (DirectSlotControl)p.getSecond()));
    }

    private void update(DirectSlotGroup group, DirectSlotControl control) {
        List<Double> all = group.controls.stream().map(DirectSlotControl::latestValue).toList();
        double thisValue = control.latestValue();
        group.field.apply(group.policy.mapping.apply(all, thisValue));
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128405_("size", this.groups.size());
        for (int i = 0; i < this.groups.size(); ++i) {
            CompoundTag groupTag = this.groups.get(i).serialize();
            tag.m_128365_("group_" + i, (Tag)groupTag);
        }
        return tag;
    }

    public void deserialize(CompoundTag tag) {
        for (int i = 0; i < this.groups.size(); ++i) {
            CompoundTag groupTag = tag.m_128469_("group_" + i);
            this.groups.get(i).deserialize(groupTag);
        }
    }

    public void deserializeClientView(CompoundTag tag) {
        int size = tag.m_128451_("size");
        this.groups.clear();
        for (int i = 0; i < size; ++i) {
            CompoundTag groupTag = tag.m_128469_("group_" + i);
            this.groups.add(new DirectSlotGroup(NumericField.EMPTY, SlotType.NONE, new ArrayList<DirectSlotControl>()));
            this.groups.get(i).deserializeClientView(groupTag);
        }
    }

    @OnlyIn(value=Dist.CLIENT)
    public boolean makeToolTip(List<Component> tooltip, boolean $) {
        Direction dir = MinecraftUtils.lookingAtFaceDirection();
        if (dir == null) {
            return true;
        }
        tooltip.add((Component)Component.m_237113_((String)"    ").m_7220_(MiscDescription.FACE_BOUND.specificFlat()).m_130940_(ChatFormatting.AQUA).m_7220_((Component)Component.m_237113_((String)(" [" + dir.m_122433_() + "]:")).m_130940_(ChatFormatting.LIGHT_PURPLE)));
        this.groups.forEach(g -> g.controls.stream().filter(c -> c.direction.test(dir)).forEach(c -> {
            int index = g.controls.indexOf(c);
            tooltip.add((Component)c.type().asComponent().m_6881_().m_130938_(s -> s.m_131140_(ChatFormatting.AQUA)).m_7220_((Component)Component.m_237113_((String)(" [" + index + "]")).m_130940_(ChatFormatting.LIGHT_PURPLE).m_130940_(ChatFormatting.ITALIC)));
        }));
        return true;
    }

    public record InitContext(SlotType type, Couple<Double> suggest) {
    }
}

