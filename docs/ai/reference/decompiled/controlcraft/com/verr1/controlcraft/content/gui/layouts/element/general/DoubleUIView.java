/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BasicUIView;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class DoubleUIView
extends BasicUIView<Double> {
    public DoubleUIView(BlockPos boundPos, NetworkKey key, LabelProvider label, Function<Double, Component> parseIn) {
        super(boundPos, key, Double.class, 0.0, label, parseIn, s -> 0.0);
    }

    public DoubleUIView(BlockPos boundPos, NetworkKey key, LabelProvider label) {
        this(boundPos, key, label, d -> Component.m_237113_((String)String.format("%7f", d)));
    }

    public static DoubleUIView of(BlockPos boundPos, NetworkKey key, LabelProvider label, Function<Double, Double> convertIn) {
        return new DoubleUIView(boundPos, key, label, d -> Component.m_237113_((String)String.format("%7f", convertIn.apply((Double)d))));
    }
}

