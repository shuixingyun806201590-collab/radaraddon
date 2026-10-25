/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.digital;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.AsyncShifter;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.Shifter;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.Summary;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.ISummarizable;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.nbt.CompoundTag;

public class ShifterLinkPort
extends BlockLinkPort
implements ISummarizable {
    private boolean async = false;
    private int parallel = 1;
    private int delay = 0;

    public ShifterLinkPort() {
        super(new Shifter(0, 1));
    }

    public void setParallel(long p) {
        p = Math.max(1L, p);
        this.parallel = (int)p;
        this.recreate();
    }

    public void setDelay(long d) {
        this.delay = (int)d;
        this.recreate();
    }

    public void setAsync(boolean async) {
        this.async = async;
        this.recreate();
    }

    public boolean async() {
        return this.async;
    }

    public long parallel() {
        return this.parallel;
    }

    public long delay() {
        return this.delay;
    }

    @Override
    public NamedComponent create() {
        return this.async ? new AsyncShifter(this.delay, this.parallel) : new Shifter(this.delay, this.parallel);
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("parallel", SerializeUtils.INT.serialize(this.parallel)).withCompound("delay", SerializeUtils.INT.serialize(this.delay)).withCompound("async", SerializeUtils.BOOLEAN.serialize(this.async)).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        if (tag.m_128441_("parallel")) {
            this.parallel = SerializeUtils.INT.deserialize(tag.m_128469_("parallel"));
        }
        if (tag.m_128441_("delay")) {
            this.delay = SerializeUtils.INT.deserialize(tag.m_128469_("delay"));
        }
        if (tag.m_128441_("async")) {
            this.async = SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("async"));
        }
        this.recreate();
        super.deserialize(tag.m_128469_("blp"));
    }

    @Override
    public Summary summary() {
        if (this.async) {
            return CimulinkFactory.ASYNC_SHIFTER.summarize(this.__raw());
        }
        return CimulinkFactory.SHIFTER.summarize(this.__raw());
    }
}

