/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.types;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Cross;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Dot;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.QTransform;
import com.verr1.controlcraft.foundation.cimulink.game.ComponentInstances;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.Inspectable;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum VectorTypes implements Inspectable<NamedComponent>,
Descriptive<VectorTypes>
{
    DOT(ComponentInstances.Inspector.of(Dot::new), List.of(Component.m_237113_((String)"Output the dot product of two vectors"))),
    CROSS(ComponentInstances.Inspector.of(Cross::new), List.of(Component.m_237113_((String)"Output the cross product of two vectors"))),
    Q_TRANSFORM(ComponentInstances.Inspector.of(QTransform::new), List.of(Component.m_237113_((String)"Output the quaternion transformation of a vector")));

    final ComponentInstances.Inspector<NamedComponent> inspector;

    private VectorTypes(ComponentInstances.Inspector<NamedComponent> inspector, List<Component> description) {
        this.inspector = inspector;
        LangUtils.registerDefaultName(this.clazz(), this, (Component)Component.m_237113_((String)this.name().toUpperCase()));
        LangUtils.registerDefaultDescription(this.clazz(), this, description);
    }

    @Override
    public VectorTypes self() {
        return this;
    }

    @Override
    public Class<VectorTypes> clazz() {
        return VectorTypes.class;
    }

    @Override
    public ComponentInstances.Inspector<NamedComponent> inspector() {
        return this.inspector;
    }

    public static void register() {
    }
}

