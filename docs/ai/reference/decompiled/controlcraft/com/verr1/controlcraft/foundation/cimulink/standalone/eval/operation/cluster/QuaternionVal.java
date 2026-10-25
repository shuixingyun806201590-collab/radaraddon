/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation.cluster;

import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Evaluator;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Val;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation.cluster.Vector3Val;

public record QuaternionVal(Val x, Val y, Val z, Val w, Evaluator eval) {
    public QuaternionVal conj() {
        return this.eval.conjugate(this);
    }

    public Vector3Val transform(Vector3Val v) {
        return this.eval.transform(this, v);
    }

    public QuaternionVal ifZeroThenUnit(Val zero, Val one) {
        Val cond = this.eval.mag(this.x, this.y, this.z, this.w).lessThan(1.0E-5);
        return new QuaternionVal(this.eval.orElse(cond, zero, this.x), this.eval.orElse(cond, zero, this.y), this.eval.orElse(cond, zero, this.z), this.eval.orElse(cond, one, this.w), this.eval);
    }
}

