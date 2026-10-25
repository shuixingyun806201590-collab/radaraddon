/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.gates.Gates;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.ValTransit;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation.MultiValFactory;
import java.util.List;
import java.util.function.Function;

public class LogicOperations {
    public static final MultiValFactory AND = LogicOperations.wrap(Gates.AND);
    public static final MultiValFactory OR = LogicOperations.wrap(Gates.OR);
    public static final MultiValFactory XOR = LogicOperations.wrap(Gates.XOR);
    public static final MultiValFactory NAND = LogicOperations.wrap(Gates.NAND);
    public static final MultiValFactory NOT = LogicOperations.wrap(Gates.NOT);

    private static MultiValFactory wrap(Function<Integer, Gates.Gate> gateFunc) {
        return (evaluator, vals) -> new ValTransit(List.of(vals), (NamedComponent)gateFunc.apply(vals.length), evaluator);
    }
}

