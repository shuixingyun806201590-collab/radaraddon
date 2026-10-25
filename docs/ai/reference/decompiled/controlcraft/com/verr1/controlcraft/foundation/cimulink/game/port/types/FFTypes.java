/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 *  net.minecraft.util.StringRepresentable
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.types;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.ComponentInstances;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.Inspectable;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNull;

public enum FFTypes implements Inspectable<NamedComponent>,
Descriptive<FFTypes>,
StringRepresentable
{
    T_FF(ComponentInstances.T_FF, ComponentUtils.literals("1->1 T Flip-Flop")),
    D_FF(ComponentInstances.D_FF, ComponentUtils.literals("1->1 D Flip-Flop")),
    JK_FF(ComponentInstances.JK_FF, ComponentUtils.literals("2->2 JK Flip-Flop")),
    RS_FF(ComponentInstances.RS_FF, ComponentUtils.literals("2->2 RS Flip-Flop")),
    ASYNC_T_FF(ComponentInstances.ASYNC_T_FF, ComponentUtils.literals("1->1 T Flip-Flop With explicit clk Port")),
    ASYNC_D_FF(ComponentInstances.ASYNC_D_FF, ComponentUtils.literals("1->1 D Flip-Flop With explicit clk Port")),
    ASYNC_JK_FF(ComponentInstances.ASYNC_JK_FF, ComponentUtils.literals("2->2 JK Flip-Flop With explicit clk Port")),
    ASYNC_RS_FF(ComponentInstances.ASYNC_RS_FF, ComponentUtils.literals("2->2 RS Flip-Flop With explicit clk Port"));

    private final ComponentInstances.Inspector<NamedComponent> inspector;

    private FFTypes(ComponentInstances.Inspector<NamedComponent> inspector, List<Component> description) {
        this.inspector = inspector;
        LangUtils.registerDefaultName(FFTypes.class, this, (Component)Component.m_237113_((String)this.name().toUpperCase()));
        LangUtils.registerDefaultDescription(FFTypes.class, this, description);
    }

    @Override
    public ComponentInstances.Inspector<NamedComponent> inspector() {
        return this.inspector;
    }

    @Override
    public FFTypes self() {
        return this;
    }

    @Override
    public Class<FFTypes> clazz() {
        return FFTypes.class;
    }

    public static void register() {
    }

    @NotNull
    public String m_7912_() {
        return this.name().toLowerCase();
    }
}

