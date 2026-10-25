/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.types;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum SensorTypes implements Descriptive<SensorTypes>
{
    OMEGA(ComponentUtils.literals("Angular Velocity Sensor")),
    VELOCITY(ComponentUtils.literals("Velocity Sensor")),
    ROTATION(ComponentUtils.literals("Rotation Sensor")),
    EULER_YXZ(ComponentUtils.literals("Euler Angle Sensor,", "Y:yaw | X:pitch | Z:roll", "Rotation Sequence: ", "1. Turn around Y-axis for yaw", "2. Turn around X-axis for pitch after step 1.", "3. Turn around Z-axis for roll after step 2.")),
    GPS(ComponentUtils.literals("GPS Sensor")),
    ALL_IN_1(ComponentUtils.literals("All-in-1 Sensor,", "Including Position, Velocity, Omega, Rotation"));


    private SensorTypes(List<Component> description) {
        LangUtils.registerDefaultName(this.clazz(), this, (Component)Component.m_237113_((String)this.name().toUpperCase()));
        LangUtils.registerDefaultDescription(this.clazz(), this, description);
    }

    @Override
    public SensorTypes self() {
        return this;
    }

    @Override
    public Class<SensorTypes> clazz() {
        return SensorTypes.class;
    }

    public static void register() {
    }
}

