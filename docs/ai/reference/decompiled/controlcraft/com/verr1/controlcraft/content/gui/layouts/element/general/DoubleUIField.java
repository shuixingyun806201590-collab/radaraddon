/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BasicUIField;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.ParseUtils;
import java.util.function.Function;
import net.minecraft.core.BlockPos;

public class DoubleUIField
extends BasicUIField<Double> {
    public DoubleUIField(BlockPos boundPos, NetworkKey key, LabelProvider titleProv) {
        super(boundPos, key, Double.class, 0.0, titleProv, d -> "" + d, ParseUtils::tryParseDouble);
    }

    public DoubleUIField(BlockPos boundPos, NetworkKey key, LabelProvider titleProv, Function<Double, Double> convertIn, Function<Double, Double> convertOut) {
        super(boundPos, key, Double.class, 0.0, titleProv, d -> String.valueOf(convertIn.apply((Double)d)), s -> (Double)convertOut.apply(ParseUtils.tryParseDouble(s)));
    }
}

