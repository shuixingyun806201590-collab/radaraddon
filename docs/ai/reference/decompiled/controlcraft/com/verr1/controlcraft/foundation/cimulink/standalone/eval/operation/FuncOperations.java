/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.Functions;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.ValTransit;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation.MultiValFactory;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation.OneValFactory;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation.TwoValFactory;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class FuncOperations {
    public static final MultiValFactory MAX = FuncOperations.wrap(Functions.MAX);
    public static final MultiValFactory MIN = FuncOperations.wrap(Functions.MIN);
    public static final MultiValFactory MUL = FuncOperations.wrap(Functions.PRODUCT);
    public static final OneValFactory ANGLE_FIX = FuncOperations.oneVal(Functions.ANGLE_FIX);
    public static final OneValFactory RAD = FuncOperations.oneVal(Functions.RAD);
    public static final OneValFactory DEG = FuncOperations.oneVal(Functions.DEG);
    public static final OneValFactory ABS = FuncOperations.oneVal(Functions.ABS);
    public static final OneValFactory SIN = FuncOperations.oneVal(Functions.SIN);
    public static final OneValFactory COS = FuncOperations.oneVal(Functions.COS);
    public static final OneValFactory TAN = FuncOperations.oneVal(Functions.TAN);
    public static final OneValFactory ASIN = FuncOperations.oneVal(Functions.ASIN);
    public static final OneValFactory ACOS = FuncOperations.oneVal(Functions.ACOS);
    public static final TwoValFactory ATAN = FuncOperations.twoVal(Functions.ATAN);
    public static final TwoValFactory POWER = FuncOperations.twoVal(Functions.POWER);
    public static final TwoValFactory DIV = FuncOperations.twoVal(Functions.DIV);

    private static MultiValFactory wrap(Function<Integer, Functions.FunctionN> func) {
        return (evaluator, vals) -> new ValTransit(List.of(vals), (NamedComponent)func.apply(vals.length), evaluator);
    }

    private static TwoValFactory twoVal(Supplier<Functions.FunctionN> func) {
        return (evaluator, a, b) -> new ValTransit(List.of(a, b), (NamedComponent)func.get(), evaluator);
    }

    private static OneValFactory oneVal(Supplier<Functions.FunctionN> func) {
        return (evaluator, a) -> new ValTransit(List.of(a), (NamedComponent)func.get(), evaluator);
    }
}

