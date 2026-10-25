/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.eval.operation.analog;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.ad.Comparator;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Evaluator;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Val;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.ValTransit;
import java.util.List;

public class Compare
extends ValTransit {
    public Compare(Val a, Val b, Evaluator evaluator) {
        super(List.of(a, b), (NamedComponent)new Comparator(), evaluator);
    }

    Comparator cast() {
        return (Comparator)this.component();
    }

    public Val ge() {
        return this.outs().get(this.cast().ge());
    }

    public Val le() {
        return this.outs().get(this.cast().le());
    }

    public Val eq() {
        return this.outs().get(this.cast().eq());
    }
}

