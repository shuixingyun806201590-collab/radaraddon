/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.types;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.Functions;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Cross;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Dot;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.LookAlong;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Magnitude;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.QMul;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.QTransform;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.SafeNorm;
import com.verr1.controlcraft.foundation.cimulink.core.components.vectors.Slerp;
import com.verr1.controlcraft.foundation.cimulink.game.ComponentInstances;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.AnalogGroups;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GroupEnum;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.Inspectable;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum AnalogTypes implements Inspectable<NamedComponent>,
Descriptive<AnalogTypes>,
GroupEnum<AnalogGroups>
{
    MIN(ComponentInstances.MIN, ComponentUtils.literals("Output the minimum value of 2 inputs"), AnalogGroups.Basic),
    MAX(ComponentInstances.MAX, ComponentUtils.literals("Output the maximum value of 2 inputs"), AnalogGroups.Basic),
    PRODUCT(ComponentInstances.PRODUCT, ComponentUtils.literals("Output the product of 2 inputs"), AnalogGroups.Basic),
    DIV(ComponentInstances.DIV, ComponentUtils.literals("Output input 0 divided by input 1"), AnalogGroups.Basic),
    POWER(ComponentInstances.POWER, ComponentUtils.literals("Output i_0 raised to the power of i_1"), AnalogGroups.Basic),
    LOGARITHM(ComponentInstances.LOGARITHM, ComponentUtils.literals("Output ln(i1) / ln(i0)"), AnalogGroups.Basic),
    ABS(ComponentInstances.ABS, ComponentUtils.literals("Output the absolute value of the input"), AnalogGroups.Basic),
    ANGLE_FIX(ComponentInstances.ANGLE_FIX, ComponentUtils.literals("Coerce the input into (-pi, pi)"), AnalogGroups.Trigonometric),
    RAD(ComponentInstances.Inspector.of(Functions.RAD::get), List.of(Component.m_237113_((String)"Convert the input from degrees to radians")), AnalogGroups.Trigonometric),
    DEG(ComponentInstances.Inspector.of(Functions.DEG::get), List.of(Component.m_237113_((String)"Convert the input from radians to degrees")), AnalogGroups.Trigonometric),
    SIN(ComponentInstances.SIN, ComponentUtils.literals("Output the sine of the input"), AnalogGroups.Trigonometric),
    COS(ComponentInstances.COS, ComponentUtils.literals("Output the cosine of the input"), AnalogGroups.Trigonometric),
    TAN(ComponentInstances.TAN, ComponentUtils.literals("Output the tangent of the input"), AnalogGroups.Trigonometric),
    ASIN(ComponentInstances.Inspector.of(Functions.ASIN::get), List.of(Component.m_237113_((String)"Output the arc sine of the input, clamped to [-pi/2, pi/2]")), AnalogGroups.Trigonometric),
    ACOS(ComponentInstances.Inspector.of(Functions.ACOS::get), List.of(Component.m_237113_((String)"Output the arc cosine of the input, clamped to [0, pi]")), AnalogGroups.Trigonometric),
    ATAN(ComponentInstances.Inspector.of(Functions.ATAN::get), List.of(Component.m_237113_((String)"Output the arc tangent of the input, clamped to [-pi/2, pi/2]")), AnalogGroups.Trigonometric),
    DOT(ComponentInstances.Inspector.of(Dot::new), List.of(Component.m_237113_((String)"Output the dot product of two vectors")), AnalogGroups.Vector),
    CROSS(ComponentInstances.Inspector.of(Cross::new), List.of(Component.m_237113_((String)"Output the cross product of two vectors")), AnalogGroups.Vector),
    Q_TRANSFORM(ComponentInstances.Inspector.of(QTransform::new), List.of(Component.m_237113_((String)"Output the quaternion transformation of a vector")), AnalogGroups.Vector),
    V_NORM(ComponentInstances.Inspector.of(SafeNorm::new), List.of(Component.m_237113_((String)"Output the norm of a vector (length)")), AnalogGroups.Vector),
    V_MAG(ComponentInstances.Inspector.of(Magnitude::new), List.of(Component.m_237113_((String)"Output the magnitude of a vector (length)")), AnalogGroups.Vector),
    V_LOOK_ALONG(ComponentInstances.Inspector.of(LookAlong::new), List.of(Component.m_237113_((String)"See org.joml.Quaterniondc#lookAlong for more information")), AnalogGroups.Vector),
    Q_SLERP(ComponentInstances.Inspector.of(Slerp::new), List.of(Component.m_237113_((String)"Output the spherical linear interpolation of two quaternions")), AnalogGroups.Vector),
    Q_MUL(ComponentInstances.Inspector.of(QMul::new), List.of(Component.m_237113_((String)"Output the multiplication of two quaternions")), AnalogGroups.Vector);

    public static final AnalogTypes[] BASIC;
    public static final AnalogTypes[] TRIGONOMETRIC;
    public static final AnalogTypes[] VECTOR;
    private final AnalogGroups subType;
    private final ComponentInstances.Inspector<NamedComponent> inspector;

    private AnalogTypes(ComponentInstances.Inspector<NamedComponent> inspector, List<Component> description, AnalogGroups subType) {
        this.inspector = inspector;
        this.subType = subType;
        LangUtils.registerDefaultName(this.clazz(), this, (Component)Component.m_237113_((String)this.name().toUpperCase()));
        LangUtils.registerDefaultDescription(this.clazz(), this, description);
    }

    @Override
    public AnalogTypes self() {
        return this;
    }

    @Override
    public Class<AnalogTypes> clazz() {
        return AnalogTypes.class;
    }

    @Override
    public ComponentInstances.Inspector<NamedComponent> inspector() {
        return this.inspector;
    }

    public static void register() {
        AnalogGroups.register();
    }

    @Override
    public AnalogGroups group() {
        return this.subType;
    }

    static {
        BASIC = new AnalogTypes[]{MIN, MAX, PRODUCT, DIV, POWER, LOGARITHM, ABS};
        TRIGONOMETRIC = new AnalogTypes[]{ANGLE_FIX, RAD, DEG, SIN, COS, TAN, ASIN, ACOS, ATAN};
        VECTOR = new AnalogTypes[]{DOT, CROSS, Q_TRANSFORM, V_NORM, V_MAG, V_LOOK_ALONG, Q_SLERP, Q_MUL};
    }
}

