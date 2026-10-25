/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.data.links;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import kotlin.Pair;
import net.minecraft.nbt.CompoundTag;

public record StringDouble(String name, Double coeff) {
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("name", SerializeUtils.STRING.serialize(this.name)).withCompound("coeff", SerializeUtils.DOUBLE.serialize(this.coeff)).build();
    }

    public static StringDouble deserialize(CompoundTag tag) {
        String name = SerializeUtils.STRING.deserialize(tag.m_128469_("name"));
        Double coeff = SerializeUtils.DOUBLE.deserialize(tag.m_128469_("coeff"));
        return new StringDouble(name, coeff);
    }

    public Pair<String, Double> mapToPair() {
        return new Pair((Object)this.name, (Object)this.coeff);
    }

    public static StringDouble fromPair(Pair<String, Double> pair) {
        return new StringDouble((String)pair.getFirst(), (Double)pair.getSecond());
    }
}

