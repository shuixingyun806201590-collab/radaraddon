/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.digital;

import com.verr1.controlcraft.foundation.cimulink.core.components.digital.gates.Gates;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.game.port.ICompilable;
import com.verr1.controlcraft.foundation.cimulink.game.port.InspectableLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GateTypes;

public class GateLinkPort
extends InspectableLinkPort<GateTypes>
implements ICompilable<Gates.Gate> {
    public GateLinkPort() {
        super(GateTypes.AND);
    }

    @Override
    protected Class<GateTypes> clazz() {
        return GateTypes.class;
    }

    @Override
    public Gates.Gate component() {
        return (Gates.Gate)this.__raw();
    }

    @Override
    public Factory<Gates.Gate> factory() {
        return switch ((GateTypes)this.getCurrentType()) {
            default -> throw new IncompatibleClassChangeError();
            case GateTypes.AND -> CimulinkFactory.AND_N;
            case GateTypes.OR -> CimulinkFactory.OR_N;
            case GateTypes.XOR -> CimulinkFactory.XOR_N;
            case GateTypes.NOT -> CimulinkFactory.NOT_N;
        };
    }
}

