/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.sensors;

import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.port.SwitchableLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.sensors.AllInOneSensor;
import com.verr1.controlcraft.foundation.cimulink.game.port.sensors.EulerSensor;
import com.verr1.controlcraft.foundation.cimulink.game.port.sensors.GPSSensor;
import com.verr1.controlcraft.foundation.cimulink.game.port.sensors.ITransformable;
import com.verr1.controlcraft.foundation.cimulink.game.port.sensors.OmegaSensor;
import com.verr1.controlcraft.foundation.cimulink.game.port.sensors.RotationSensor;
import com.verr1.controlcraft.foundation.cimulink.game.port.sensors.VelocitySensor;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.SensorTypes;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.nbt.CompoundTag;

public class SensorLinkPort
extends SwitchableLinkPort<SensorTypes>
implements ITransformable {
    public SensorLinkPort(SensorBlockEntity sbe) {
        super(SensorTypes.OMEGA, t -> SensorLinkPort.create(t, sbe));
    }

    public static NamedComponent create(SensorTypes t, SensorBlockEntity sbe) {
        return switch (t) {
            default -> throw new IncompatibleClassChangeError();
            case SensorTypes.OMEGA -> new OmegaSensor(sbe);
            case SensorTypes.VELOCITY -> new VelocitySensor(sbe);
            case SensorTypes.ROTATION -> new RotationSensor(sbe);
            case SensorTypes.EULER_YXZ -> new EulerSensor(sbe);
            case SensorTypes.GPS -> new GPSSensor(sbe);
            case SensorTypes.ALL_IN_1 -> new AllInOneSensor(sbe);
        };
    }

    @Override
    public void setLocal(boolean local) {
        NamedComponent namedComponent = this.__raw();
        if (namedComponent instanceof ITransformable) {
            ITransformable os = (ITransformable)((Object)namedComponent);
            os.setLocal(local);
        }
    }

    @Override
    public boolean local() {
        NamedComponent namedComponent = this.__raw();
        if (namedComponent instanceof ITransformable) {
            ITransformable os = (ITransformable)((Object)namedComponent);
            return os.local();
        }
        return false;
    }

    @Override
    protected Class<SensorTypes> clazz() {
        return SensorTypes.class;
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("super", super.serialize()).withCompound("transform", SerializeUtils.BOOLEAN.serialize(this.local())).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        super.deserialize(tag.m_128469_("super"));
        this.setLocal(SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("transform")));
    }
}

