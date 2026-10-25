/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import com.verr1.controlcraft.utils.MathUtils;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.chat.Component;

public enum LerpType implements Descriptive<LerpType>
{
    LINEAR(v -> v, ComponentUtils.literals("Linear Interpolation", "v -> v")),
    RATE_3$2(v -> Math.pow(v, 1.5), ComponentUtils.literals("Power Interpolation", "v -> v ^ 1.5")),
    EXP(v -> (Math.exp(v) - 1.0) / (MathUtils.EXP_1 - 1.0), ComponentUtils.literals("Exponent Interpolation", "v -> (e ^ x - 1) / (e - 1)"));

    public final Function<Double, Double> interpolate;

    private LerpType(Function<Double, Double> interpolate, List<Component> description) {
        this.interpolate = interpolate;
        LangUtils.registerDefaultName(LerpType.class, this, (Component)Component.m_237113_((String)this.name().toUpperCase()));
        LangUtils.registerDefaultDescription(LerpType.class, this, description);
    }

    @Override
    public LerpType self() {
        return this;
    }

    @Override
    public Class<LerpType> clazz() {
        return LerpType.class;
    }

    public static void register() {
        LangUtils.registerDefaultDescription(LerpType.class, ComponentUtils.literals("Decides How To Interpolate for signal / 15"));
    }
}

