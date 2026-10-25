/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.data.links;

import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public class ValueStatus {
    public static final ValueStatus EMPTY = new ValueStatus();
    public static final Serializer<List<Double>> VALUES = SerializeUtils.ofList(SerializeUtils.DOUBLE);
    public final List<Double> inputValues = new ArrayList<Double>();
    public final List<Double> outputValues = new ArrayList<Double>();

    public ValueStatus() {
    }

    public ValueStatus(List<Double> inputValues, List<Double> outputValues) {
        this.inputValues.addAll(inputValues);
        this.outputValues.addAll(outputValues);
    }

    public static CompoundTag summarize(BlockLinkPort blp) {
        return CompoundTagBuilder.create().withCompound("inputValues", VALUES.serialize(blp.inputs())).withCompound("outputValues", VALUES.serialize(blp.outputs())).build();
    }

    public static ValueStatus deserialize(CompoundTag tag) {
        return new ValueStatus(VALUES.deserialize(tag.m_128469_("inputValues")), VALUES.deserialize(tag.m_128469_("outputValues")));
    }
}

