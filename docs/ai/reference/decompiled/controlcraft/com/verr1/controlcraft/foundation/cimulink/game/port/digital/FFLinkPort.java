/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.digital;

import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.Summary;
import com.verr1.controlcraft.foundation.cimulink.game.port.ISummarizable;
import com.verr1.controlcraft.foundation.cimulink.game.port.InspectableLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.FFTypes;

public class FFLinkPort
extends InspectableLinkPort<FFTypes>
implements ISummarizable {
    public FFLinkPort() {
        super(FFTypes.D_FF);
    }

    @Override
    protected Class<FFTypes> clazz() {
        return FFTypes.class;
    }

    @Override
    public Summary summary() {
        return switch ((FFTypes)this.getCurrentType()) {
            default -> throw new IncompatibleClassChangeError();
            case FFTypes.D_FF -> CimulinkFactory.D_FF.summarize(this.__raw());
            case FFTypes.T_FF -> CimulinkFactory.T_FF.summarize(this.__raw());
            case FFTypes.RS_FF -> CimulinkFactory.RS_FF.summarize(this.__raw());
            case FFTypes.JK_FF -> CimulinkFactory.JK_FF.summarize(this.__raw());
            case FFTypes.ASYNC_T_FF -> CimulinkFactory.ASYNC_T_FF.summarize(this.__raw());
            case FFTypes.ASYNC_D_FF -> CimulinkFactory.ASYNC_D_FF.summarize(this.__raw());
            case FFTypes.ASYNC_JK_FF -> CimulinkFactory.ASYNC_JK_FF.summarize(this.__raw());
            case FFTypes.ASYNC_RS_FF -> CimulinkFactory.ASYNC_RS_FF.summarize(this.__raw());
        };
    }
}

