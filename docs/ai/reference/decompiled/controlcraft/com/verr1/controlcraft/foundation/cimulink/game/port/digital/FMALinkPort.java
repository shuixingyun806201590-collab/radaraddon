/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.digital;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.LinearAdder;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.ICompilable;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.List;
import kotlin.Pair;
import net.minecraft.nbt.CompoundTag;

public class FMALinkPort
extends BlockLinkPort
implements ICompilable<LinearAdder> {
    private final List<Double> cachedNewCoefficients = new ArrayList<Double>(List.of(Double.valueOf(1.0), Double.valueOf(1.0)));
    public static final Serializer<List<Double>> COEFF_SERIALIZER = SerializeUtils.ofList(SerializeUtils.DOUBLE);

    public FMALinkPort() {
        super(new LinearAdder(List.of(Double.valueOf(1.0), Double.valueOf(1.0))));
    }

    public void setCoefficients(List<Double> all) {
        if (all.size() != this.n()) {
            this.resetCoefficients(all);
        } else {
            ((LinearAdder)this.__raw()).setCoefficients(all);
        }
    }

    public void setCoefficient(int index, double coeff) {
        if (index < 0 || index > this.n()) {
            return;
        }
        ((LinearAdder)this.__raw()).setCoefficient(index, coeff);
    }

    public List<Double> viewCoefficients() {
        return ((LinearAdder)this.__raw()).viewCoefficients();
    }

    private void setCached(List<Double> all) {
        this.cachedNewCoefficients.clear();
        this.cachedNewCoefficients.addAll(all);
    }

    private void resetCoefficients(List<Double> all) {
        this.setCached(all);
        this.recreate();
    }

    public void setNamedCoefficients(List<Pair<String, Double>> all) {
        if (all.size() != this.n()) {
            return;
        }
        ((LinearAdder)this.__raw()).setNamedCoefficients(all);
    }

    public void setNamedCoefficient(String index, double coeff) {
        ((LinearAdder)this.__raw()).setNamedCoefficient(index, coeff);
    }

    public List<Pair<String, Double>> viewNamedCoefficients() {
        return ((LinearAdder)this.__raw()).viewNamedCoefficients();
    }

    private void resetNamedCoefficients(List<Pair<String, Double>> all) {
        ArrayList<Double> arranged = new ArrayList<Double>(ArrayUtils.ListOf(all.size(), 1.0));
        for (Pair<String, Double> stringDoublePair : all) {
            arranged.set(this.in((String)stringDoublePair.getFirst()), (Double)stringDoublePair.getSecond());
        }
        this.resetCoefficients(arranged);
    }

    @Override
    public NamedComponent create() {
        return new LinearAdder(this.cachedNewCoefficients);
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("coeff", COEFF_SERIALIZER.serialize(this.viewCoefficients())).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        if (tag.m_128441_("coeff")) {
            this.resetCoefficients(COEFF_SERIALIZER.deserialize(tag.m_128469_("coeff")));
        }
        super.deserialize(tag.m_128469_("blp"));
    }

    @Override
    public LinearAdder component() {
        return (LinearAdder)this.__raw();
    }

    @Override
    public Factory<LinearAdder> factory() {
        return CimulinkFactory.FMA;
    }
}

