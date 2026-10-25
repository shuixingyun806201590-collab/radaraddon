/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.eval;

import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.Circuit;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Evaluator;

public class Submodule {
    public final Evaluator evaluator;

    public Submodule(Evaluator evaluator) {
        this.evaluator = evaluator;
    }

    public Circuit build() {
        return this.evaluator.evaluate().buildContext().buildCircuit();
    }
}

