/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.general.da;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.Decoder;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Combinational;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPortName;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public class Multiplexer
extends Combinational {
    private final int bits;

    public Multiplexer(int bits) {
        super(ArrayUtils.flatten(ArrayUtils.createWithPrefix("sel_", bits), ArrayUtils.createInputNames(1 << bits)), ArrayUtils.SINGLE_OUTPUT);
        this.bits = bits;
    }

    public String dat(int i) {
        return this.in(i + this.bits);
    }

    public String sel(int i) {
        return this.in(i);
    }

    public ComponentPortName __sel(int i) {
        return this.__in(i);
    }

    public ComponentPortName __dat(int i) {
        return this.__in(i + this.bits);
    }

    @Override
    protected List<Double> transform(List<Double> inputs) {
        List<Boolean> sel = ArrayUtils.mapToList(inputs.subList(0, this.bits), d -> d > 0.5);
        List<Double> dat = inputs.subList(this.bits, inputs.size());
        return List.of(this.transformInternal(sel, dat));
    }

    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("bits", SerializeUtils.INT.serialize(this.bits)).build();
    }

    public static Multiplexer deserialize(CompoundTag tag) {
        return new Multiplexer(SerializeUtils.INT.deserializeOrElse(tag.m_128469_("bits"), 1));
    }

    protected Double transformInternal(List<Boolean> sel, List<Double> dat) {
        return dat.get(Decoder.decode(sel));
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.MUX;
    }
}

