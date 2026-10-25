/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.digital.gates;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.BooleanCombinational;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.nbt.CompoundTag;

public class FlexibleGate
extends BooleanCombinational {
    public static final Serializer<List<Boolean>> SER = SerializeUtils.ofList(SerializeUtils.BOOLEAN);
    public final List<Boolean> mask;
    public final List<Boolean> maskView;
    public boolean outputMask = true;
    public boolean isAndGate = true;

    public FlexibleGate(int n) {
        super(ArrayUtils.createInputNames(n), ArrayUtils.SINGLE_OUTPUT);
        this.mask = new ArrayList<Boolean>(ArrayUtils.ListOf(n, false));
        this.maskView = Collections.unmodifiableList(this.mask);
    }

    public FlexibleGate convertTo(int n) {
        FlexibleGate newGate = new FlexibleGate(n);
        newGate.setMask(this.mask.subList(0, Math.min(this.mask.size(), n)));
        newGate.setOutputMask(this.outputMask);
        newGate.setAndGate(this.isAndGate);
        return newGate;
    }

    public List<Boolean> viewMask() {
        return this.maskView;
    }

    public void setAndGate(boolean isAndGate) {
        this.isAndGate = isAndGate;
    }

    public boolean isAndGate() {
        return this.isAndGate;
    }

    public void setMask(List<Boolean> newMask) {
        for (int i = 0; i < Math.min(this.mask.size(), newMask.size()); ++i) {
            this.mask.set(i, newMask.get(i));
        }
    }

    public void setMask(int index, boolean value) {
        if (index >= 0 && index < this.mask.size()) {
            this.mask.set(index, value);
        }
    }

    public boolean outputMask() {
        return this.outputMask;
    }

    public void setOutputMask(boolean outputMask) {
        this.outputMask = outputMask;
    }

    @Override
    protected List<Boolean> transformBoolean(List<Boolean> inputs) {
        ArrayUtils.AssertSameSize(inputs, this.mask);
        return this.isAndGate ? this.transformAnd(inputs) : this.transformOr(inputs);
    }

    protected List<Boolean> maskIn(List<Boolean> inputs) {
        return IntStream.range(0, this.n()).mapToObj(i -> (Boolean)inputs.get(i) ^ this.mask.get(i)).toList();
    }

    protected List<Boolean> transformAnd(List<Boolean> inputs) {
        boolean out = this.outputMask ^ this.maskIn(inputs).stream().reduce(true, (a, b) -> a != false && b != false);
        return List.of(Boolean.valueOf(out));
    }

    protected List<Boolean> transformOr(List<Boolean> inputs) {
        boolean out = this.outputMask ^ this.maskIn(inputs).stream().reduce(false, (a, b) -> a != false || b != false);
        return List.of(Boolean.valueOf(out));
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.F_GATE;
    }

    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("mask", SER.serialize(this.mask)).withCompound("outputMask", SerializeUtils.BOOLEAN.serialize(this.outputMask)).withCompound("isAndGate", SerializeUtils.BOOLEAN.serialize(this.isAndGate)).build();
    }

    public static FlexibleGate deserialize(CompoundTag tag) {
        List<Boolean> mask = SER.deserialize(tag.m_128469_("mask"));
        boolean outputMask = SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("outputMask"));
        boolean isAndGate = SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isAndGate"));
        FlexibleGate gate = new FlexibleGate(mask.size());
        gate.setMask(mask);
        gate.setOutputMask(outputMask);
        gate.setAndGate(isAndGate);
        return gate;
    }
}

