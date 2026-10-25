/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.analog;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Combinational;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import kotlin.Pair;
import net.minecraft.nbt.CompoundTag;

public class LinearAdder
extends Combinational {
    private static final Serializer<List<Double>> COEFF = SerializeUtils.ofList(SerializeUtils.DOUBLE);
    private final ArrayList<Double> coefficients;
    private final List<Double> coefficientsView;

    public LinearAdder(List<Double> coefficients) {
        super(ArrayUtils.createInputNames(coefficients.size()), ArrayUtils.SINGLE_OUTPUT);
        this.coefficients = new ArrayList<Double>(coefficients);
        this.coefficientsView = Collections.unmodifiableList(this.coefficients);
    }

    public LinearAdder(double ... coeffs) {
        this(Arrays.stream(coeffs).boxed().toList());
    }

    public void setCoefficients(List<Double> newCoefficients) {
        if (newCoefficients.size() != this.coefficients.size()) {
            return;
        }
        for (int i = 0; i < this.coefficients.size(); ++i) {
            this.coefficients.set(i, newCoefficients.get(i));
        }
    }

    public void setCoefficient(int index, double value) {
        if (index < 0 || index >= this.n()) {
            return;
        }
        this.coefficients.set(index, value);
    }

    public List<Double> viewCoefficients() {
        return this.coefficientsView;
    }

    public void setNamedCoefficients(List<Pair<String, Double>> newCoefficients) {
        if (newCoefficients.size() != this.coefficients.size()) {
            return;
        }
        for (Pair<String, Double> newCoefficient : newCoefficients) {
            this.setNamedCoefficient((String)newCoefficient.getFirst(), (Double)newCoefficient.getSecond());
        }
    }

    public void setNamedCoefficient(String name, double value) {
        this.setCoefficient(this.in(name), value);
    }

    public List<Pair<String, Double>> viewNamedCoefficients() {
        return IntStream.range(0, this.n()).mapToObj(i -> new Pair((Object)this.in(i), (Object)this.coefficients.get(i))).toList();
    }

    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("coeff", COEFF.serialize(this.coefficients)).build();
    }

    public static LinearAdder deserialize(CompoundTag tag) {
        return new LinearAdder(COEFF.deserialize(tag.m_128469_("coeff")));
    }

    @Override
    protected List<Double> transform(List<Double> inputs) {
        ArrayUtils.AssertSize(inputs, this.n());
        double result = 0.0;
        for (int i = 0; i < this.n(); ++i) {
            result += inputs.get(i) * this.coefficients.get(i);
        }
        return List.of(Double.valueOf(result));
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.FMA;
    }
}

