/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.core.registry;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.AsyncShifter;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.Functions;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.LinearAdder;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.Shifter;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.Circuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.AsyncDFlipFlop;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.AsyncJKFlipFlop;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.AsyncRSFlipFlop;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.AsyncTFlipFlop;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.FlipFlops;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.gates.FlexibleGate;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.gates.Gates;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.ad.Comparator;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.da.Multiplexer;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.Luacuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.sources.DirectCurrent;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Cross;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Dot;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.LookAlong;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Magnitude;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.QMul;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.QTransform;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.SafeNorm;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Slerp;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.Summary;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;

public class CimulinkFactory {
    public static final Map<String, Factory<?>> REGISTRY = new HashMap();
    private static final String PREFIX = "cimulink:";
    public static final Factory<Circuit> CIRCUIT = CimulinkFactory.register(SerializeUtils.of(Circuit::serialize, Circuit::deserialize), Circuit.class, CimulinkFactory.defaultID("circuit"));
    public static final Factory<Luacuit> LUACUIT = CimulinkFactory.register(SerializeUtils.of(Luacuit::serialize, Luacuit::deserialize), Luacuit.class, CimulinkFactory.defaultID("luacuit"));
    public static final Factory<DirectCurrent> DC = CimulinkFactory.register(SerializeUtils.of(DirectCurrent::serialize, DirectCurrent::deserialize), DirectCurrent.class, CimulinkFactory.defaultID("direct_current"));
    public static final Factory<Comparator> COMPARATOR = CimulinkFactory.register(CimulinkFactory.createParamLess(Comparator::new), Comparator.class, CimulinkFactory.defaultID("comparator"));
    public static final Factory<NamedComponent> D_FF = CimulinkFactory.register(CimulinkFactory.createParamLess(FlipFlops.D_FF::get), NamedComponent.class, CimulinkFactory.defaultID("dff"));
    public static final Factory<NamedComponent> T_FF = CimulinkFactory.register(CimulinkFactory.createParamLess(FlipFlops.T_FF::get), NamedComponent.class, CimulinkFactory.defaultID("tff"));
    public static final Factory<NamedComponent> JK_FF = CimulinkFactory.register(CimulinkFactory.createParamLess(FlipFlops.JK_FF::get), NamedComponent.class, CimulinkFactory.defaultID("jkff"));
    public static final Factory<NamedComponent> RS_FF = CimulinkFactory.register(CimulinkFactory.createParamLess(FlipFlops.RS_FF::get), NamedComponent.class, CimulinkFactory.defaultID("rsff"));
    public static final Factory<AsyncDFlipFlop> ASYNC_D_FF = CimulinkFactory.register(CimulinkFactory.createParamLess(AsyncDFlipFlop::new), AsyncDFlipFlop.class, CimulinkFactory.defaultID("async_dff"));
    public static final Factory<AsyncTFlipFlop> ASYNC_T_FF = CimulinkFactory.register(CimulinkFactory.createParamLess(AsyncTFlipFlop::new), AsyncTFlipFlop.class, CimulinkFactory.defaultID("async_tff"));
    public static final Factory<AsyncRSFlipFlop> ASYNC_RS_FF = CimulinkFactory.register(CimulinkFactory.createParamLess(AsyncRSFlipFlop::new), AsyncRSFlipFlop.class, CimulinkFactory.defaultID("async_rsff"));
    public static final Factory<AsyncJKFlipFlop> ASYNC_JK_FF = CimulinkFactory.register(CimulinkFactory.createParamLess(AsyncJKFlipFlop::new), AsyncJKFlipFlop.class, CimulinkFactory.defaultID("async_jkff"));
    public static final Factory<LinearAdder> FMA = CimulinkFactory.register(SerializeUtils.of(LinearAdder::serialize, LinearAdder::deserialize), LinearAdder.class, CimulinkFactory.defaultID("fma"));
    public static final Factory<Functions.FunctionN> PRODUCT = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.PRODUCT.apply(Functions.deserializeN(t))), Functions.FunctionN.class, CimulinkFactory.defaultID("product"));
    public static final Factory<Functions.FunctionN> DIV = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.DIV.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("divide"));
    public static final Factory<Functions.FunctionN> MAX = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.MAX.apply(Functions.deserializeN(t))), Functions.FunctionN.class, CimulinkFactory.defaultID("max"));
    public static final Factory<Functions.FunctionN> MIN = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.MIN.apply(Functions.deserializeN(t))), Functions.FunctionN.class, CimulinkFactory.defaultID("min"));
    public static final Factory<Functions.FunctionN> ANGLE_FIX = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.ANGLE_FIX.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("angle_fix"));
    public static final Factory<Functions.FunctionN> RAD = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.RAD.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("toRadians"));
    public static final Factory<Functions.FunctionN> DEG = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.DEG.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("toDegrees"));
    public static final Factory<Functions.FunctionN> POWER = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.POWER.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("power"));
    public static final Factory<Functions.FunctionN> LOGARITHM = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.LOGARITHMIC.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("logarithm"));
    public static final Factory<Functions.FunctionN> ABS = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.ABS.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("abs"));
    public static final Factory<Functions.FunctionN> SIN = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.SIN.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("sin"));
    public static final Factory<Functions.FunctionN> COS = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.COS.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("cos"));
    public static final Factory<Dot> V_DOT = CimulinkFactory.register(Dot::new, Dot.class);
    public static final Factory<Cross> V_CROSS = CimulinkFactory.register(Cross::new, Cross.class);
    public static final Factory<QTransform> V_TRANSFORM = CimulinkFactory.register(QTransform::new, QTransform.class);
    public static final Factory<SafeNorm> V_NORM = CimulinkFactory.register(SafeNorm::new, SafeNorm.class);
    public static final Factory<Magnitude> V_MAG = CimulinkFactory.register(Magnitude::new, Magnitude.class);
    public static final Factory<LookAlong> Q_LOOK_ALONG = CimulinkFactory.register(LookAlong::new, LookAlong.class);
    public static final Factory<QMul> Q_MUL = CimulinkFactory.register(QMul::new, QMul.class);
    public static final Factory<Slerp> Q_SLERP = CimulinkFactory.register(Slerp::new, Slerp.class);
    public static final Factory<Functions.FunctionN> TAN = CimulinkFactory.register(SerializeUtils.of(Functions.FunctionN::serialize, t -> Functions.TAN.get()), Functions.FunctionN.class, CimulinkFactory.defaultID("tan"));
    public static final Factory<Functions.FunctionN> ASIN = CimulinkFactory.register(Functions.ASIN, Functions.FunctionN.class, "asin");
    public static final Factory<Functions.FunctionN> ACOS = CimulinkFactory.register(Functions.ACOS, Functions.FunctionN.class, "acos");
    public static final Factory<Functions.FunctionN> ATAN = CimulinkFactory.register(Functions.ATAN, Functions.FunctionN.class, "atan");
    public static final Factory<FlexibleGate> F_GATE = CimulinkFactory.register(SerializeUtils.of(FlexibleGate::serialize, FlexibleGate::deserialize), FlexibleGate.class, CimulinkFactory.defaultID("flexible_gate"));
    public static final Factory<Gates.Gate> AND_N = CimulinkFactory.register(SerializeUtils.of(Gates.Gate::serialize, t -> Gates.AND.apply(Gates.deserializeN(t))), Gates.Gate.class, CimulinkFactory.defaultID("and"));
    public static final Factory<Gates.Gate> OR_N = CimulinkFactory.register(SerializeUtils.of(Gates.Gate::serialize, t -> Gates.OR.apply(Gates.deserializeN(t))), Gates.Gate.class, CimulinkFactory.defaultID("or"));
    public static final Factory<Gates.Gate> NOT_N = CimulinkFactory.register(SerializeUtils.of(Gates.Gate::serialize, t -> Gates.NOT.apply(Gates.deserializeN(t))), Gates.Gate.class, CimulinkFactory.defaultID("not"));
    public static final Factory<Gates.Gate> XOR_N = CimulinkFactory.register(SerializeUtils.of(Gates.Gate::serialize, t -> Gates.XOR.apply(Gates.deserializeN(t))), Gates.Gate.class, CimulinkFactory.defaultID("xor"));
    public static final Factory<Multiplexer> MUX = CimulinkFactory.register(SerializeUtils.of(Multiplexer::serialize, Multiplexer::deserialize), Multiplexer.class, CimulinkFactory.defaultID("mux"));
    public static final Factory<Shifter> SHIFTER = CimulinkFactory.register(SerializeUtils.of(Shifter::serialize, Shifter::deserialize), Shifter.class, CimulinkFactory.defaultID("shifter"));
    public static final Factory<AsyncShifter> ASYNC_SHIFTER = CimulinkFactory.register(SerializeUtils.of(AsyncShifter::serialize, AsyncShifter::deserialize), AsyncShifter.class, CimulinkFactory.defaultID("async_shifter"));

    private static <T extends NamedComponent> Factory<T> register(Serializer<T> serializer, Class<T> clazz, String ID) {
        if (REGISTRY.containsKey(ID)) {
            throw new IllegalArgumentException("Factory with ID " + ID + " already exists.");
        }
        Factory<T> factory = new Factory<T>(serializer, clazz, ID);
        REGISTRY.put(ID, factory);
        return factory;
    }

    private static <T extends NamedComponent> Factory<T> register(Supplier<T> argLessFactory, Class<T> clazz) {
        return CimulinkFactory.register(SerializeUtils.of($ -> new CompoundTag(), $ -> (NamedComponent)argLessFactory.get()), clazz, CimulinkFactory.defaultID(clazz.getSimpleName().toLowerCase()));
    }

    private static <T extends NamedComponent> Factory<T> register(Supplier<T> argLessFactory, Class<T> clazz, String ID) {
        return CimulinkFactory.register(SerializeUtils.of($ -> new CompoundTag(), $ -> (NamedComponent)argLessFactory.get()), clazz, CimulinkFactory.defaultID(ID));
    }

    private static String defaultID(String name) {
        return PREFIX + name;
    }

    public static <T extends NamedComponent> T restore(Summary summary, Class<T> clazz) {
        Factory<?> factory = REGISTRY.get(summary.registerName());
        if (factory == null) {
            throw new IllegalArgumentException("No factory registered for ID: " + summary.registerName());
        }
        NamedComponent component = (NamedComponent)factory.serializer.deserialize(summary.componentTag());
        if (!clazz.isAssignableFrom(component.getClass())) {
            throw new IllegalArgumentException("Component " + component.getClass().getName() + " is not assignable to " + clazz.getName());
        }
        return (T)((NamedComponent)clazz.cast(component));
    }

    public static <T extends NamedComponent> Serializer<T> createParamLess(Supplier<T> initializer) {
        return SerializeUtils.of($ -> new CompoundTag(), $ -> (NamedComponent)initializer.get());
    }

    public static void register() {
    }

    public static interface ComponentDeserializer {
        public NamedComponent deserialize(CompoundTag var1);
    }
}

