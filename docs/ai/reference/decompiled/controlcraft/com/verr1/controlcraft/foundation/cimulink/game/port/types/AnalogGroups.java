/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.types;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.AnalogTypes;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.EnumGroup;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum AnalogGroups implements Descriptive<AnalogGroups>,
EnumGroup<AnalogTypes>
{
    Basic(ComponentUtils.literals("Basic analog operations")),
    Trigonometric(ComponentUtils.literals("Trigonometric functions")),
    Vector(ComponentUtils.literals("Vector operations"));


    private AnalogGroups(List<Component> description) {
        LangUtils.registerDefaultName(this.clazz(), this, (Component)Component.m_237113_((String)this.name().toUpperCase()));
        LangUtils.registerDefaultDescription(this.clazz(), this, description);
    }

    @Override
    public AnalogGroups self() {
        return this;
    }

    @Override
    public Class<AnalogGroups> clazz() {
        return AnalogGroups.class;
    }

    public AnalogTypes[] members() {
        return switch (this) {
            default -> throw new IncompatibleClassChangeError();
            case Basic -> AnalogTypes.BASIC;
            case Trigonometric -> AnalogTypes.TRIGONOMETRIC;
            case Vector -> AnalogTypes.VECTOR;
        };
    }

    public static void register() {
    }
}

