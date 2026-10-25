/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.analog;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Combinational;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;

public class Functions {
    public static final Function<Integer, FunctionN> PRODUCT = n -> new FunctionN((int)n){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(inputs.stream().reduce(1.0, (a, b) -> a * b));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.PRODUCT;
        }
    };
    public static final Supplier<FunctionN> DIV = () -> new FunctionN(2){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(MathUtils.safeDiv(inputs.get(0), inputs.get(1))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.DIV;
        }
    };
    public static final Function<Integer, FunctionN> MAX = n -> new FunctionN((int)n){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(inputs.stream().max(Double::compareTo).orElse(0.0));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.MAX;
        }
    };
    public static final Function<Integer, FunctionN> MIN = n -> new FunctionN((int)n){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(inputs.stream().min(Double::compareTo).orElse(0.0));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.MIN;
        }
    };
    public static final Supplier<FunctionN> ANGLE_FIX = () -> new FunctionN(1){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(MathUtils.radErrFix(inputs.get(0))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.ANGLE_FIX;
        }
    };
    public static final Supplier<FunctionN> RAD = () -> new FunctionN(1){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(Math.toRadians(inputs.get(0))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.RAD;
        }
    };
    public static final Supplier<FunctionN> DEG = () -> new FunctionN(1){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(Math.toDegrees(inputs.get(0))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.DEG;
        }
    };
    public static final Supplier<FunctionN> POWER = () -> new FunctionN(2){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            int floorExponent;
            double base = inputs.get(0);
            double exponent = inputs.get(1);
            if (Math.abs(exponent - (double)(floorExponent = (int)Math.floor(exponent))) < 1.0E-10) {
                boolean odd = floorExponent % 2 != 0;
                double sign = odd ? Math.signum(base) : 1.0;
                return List.of(Double.valueOf(sign * Math.pow(Math.abs(base), floorExponent)));
            }
            double sign = Math.signum(base);
            return List.of(Double.valueOf(sign * Math.pow(Math.abs(base), exponent)));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.POWER;
        }
    };
    public static final Supplier<FunctionN> LOGARITHMIC = () -> new FunctionN(2){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            double base = inputs.get(0);
            double target = inputs.get(1);
            return List.of(Double.valueOf(MathUtils.safeDiv(Math.log(Math.abs(target)), Math.log(Math.abs(base)))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.LOGARITHM;
        }
    };
    public static final Supplier<FunctionN> ABS = () -> new FunctionN(1){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(Math.abs(inputs.get(0))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.ABS;
        }
    };
    public static final Supplier<FunctionN> SIN = () -> new FunctionN(1){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(Math.sin(inputs.get(0))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.SIN;
        }
    };
    public static final Supplier<FunctionN> COS = () -> new FunctionN(1){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(Math.cos(inputs.get(0))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.COS;
        }
    };
    public static final Supplier<FunctionN> TAN = () -> new FunctionN(1){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(Math.tan(inputs.get(0))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.TAN;
        }
    };
    public static final Supplier<FunctionN> ASIN = () -> new FunctionN(1){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(MathUtils.safeAsin(inputs.get(0))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.ASIN;
        }
    };
    public static final Supplier<FunctionN> ACOS = () -> new FunctionN(1){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(MathUtils.safeAcos(inputs.get(0))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.ACOS;
        }
    };
    public static final Supplier<FunctionN> ATAN = () -> new FunctionN(2){

        @Override
        protected List<Double> transform(List<Double> inputs) {
            return List.of(Double.valueOf(Math.atan2(inputs.get(0), inputs.get(1))));
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.ATAN;
        }
    };

    public static int deserializeN(CompoundTag tag) {
        return SerializeUtils.INT.deserialize(tag.m_128469_("n"));
    }

    public static abstract class FunctionN
    extends Combinational {
        private final int n;

        public FunctionN(int n) {
            super(ArrayUtils.createInputNames(n), ArrayUtils.SINGLE_OUTPUT);
            this.n = n;
        }

        public CompoundTag serialize() {
            return CompoundTagBuilder.create().withCompound("n", SerializeUtils.INT.serialize(this.n)).build();
        }
    }
}

