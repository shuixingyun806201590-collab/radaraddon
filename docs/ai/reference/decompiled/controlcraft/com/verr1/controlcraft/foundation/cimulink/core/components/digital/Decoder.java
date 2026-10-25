/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.digital;

import com.verr1.controlcraft.foundation.cimulink.core.components.digital.BooleanCombinational;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.List;

public class Decoder
extends BooleanCombinational {
    public Decoder(int n) {
        super(ArrayUtils.createInputNames(n), ArrayUtils.createOutputNames(1 << n));
    }

    @Override
    protected List<Boolean> transformBoolean(List<Boolean> inputs) {
        List<Boolean> outputs = ArrayUtils.ListOf(this.m(), false);
        outputs.set(Decoder.decode(inputs), true);
        return outputs;
    }

    public static int decode(List<Boolean> inputs) {
        int index = 0;
        for (int i = 0; i < inputs.size(); ++i) {
            if (!inputs.get(i).booleanValue()) continue;
            index |= 1 << i;
        }
        return index;
    }
}

