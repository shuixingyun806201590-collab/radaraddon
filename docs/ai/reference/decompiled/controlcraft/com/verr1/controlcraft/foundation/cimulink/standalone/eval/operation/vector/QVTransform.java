/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation.vector;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.QTransform;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Evaluator;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Val;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.ValTransit;
import java.util.List;

public class QVTransform
extends ValTransit {
    public QVTransform(Val qx, Val qy, Val qz, Val qw, Val vx, Val vy, Val vz, Evaluator evaluator) {
        super(List.of(qx, qy, qz, qw, vx, vy, vz), (NamedComponent)new QTransform(), evaluator);
    }

    public Val x() {
        return this.outs().get(QTransform.x());
    }

    public Val y() {
        return this.outs().get(QTransform.y());
    }

    public Val z() {
        return this.outs().get(QTransform.z());
    }
}

