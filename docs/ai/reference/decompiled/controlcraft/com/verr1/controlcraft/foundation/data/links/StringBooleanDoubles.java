/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.data.links;

import com.verr1.controlcraft.foundation.data.links.StringBooleanDouble;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public record StringBooleanDoubles(List<StringBooleanDouble> contents) {
    public static final Serializer<List<StringBooleanDouble>> SER = SerializeUtils.ofList(SerializeUtils.of(StringBooleanDouble::serialize, StringBooleanDouble::deserialize));
    public static final StringBooleanDoubles EMPTY = new StringBooleanDoubles(List.of());

    public CompoundTag serialize() {
        return SER.serialize(this.contents);
    }

    public static StringBooleanDoubles deserialize(CompoundTag tag) {
        return new StringBooleanDoubles(SER.deserialize(tag));
    }
}

