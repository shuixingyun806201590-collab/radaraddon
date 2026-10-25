/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation.cluster;

import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Evaluator;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Val;
import java.util.List;

public record Vector3Val(Val x, Val y, Val z, Evaluator eval) {
    public Vector3Val normalize() {
        List<Val> n = this.eval.norm(this.x, this.y, this.z);
        return new Vector3Val(n.get(0), n.get(1), n.get(2), this.eval);
    }

    public Val lengthSquare() {
        return this.eval.add(this.x.mul(this.x), this.y.mul(this.y), this.z.mul(this.z));
    }

    public Vector3Val sub(Vector3Val other) {
        return new Vector3Val(this.x.sub(other.x), this.y.sub(other.y), this.z.sub(other.z), this.eval);
    }

    public Val length() {
        return this.eval.sqrt(this.lengthSquare());
    }

    public Val dot(Vector3Val other) {
        return this.eval.dot(this, other);
    }

    public Vector3Val scale(Val s) {
        return new Vector3Val(this.x.mul(s), this.y.mul(s), this.z.mul(s), this.eval);
    }

    public Vector3Val add(Vector3Val other) {
        return new Vector3Val(this.x.add(other.x), this.y.add(other.y), this.z.add(other.z), this.eval);
    }
}

