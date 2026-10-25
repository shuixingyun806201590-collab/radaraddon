/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.digital;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.gates.FlexibleGate;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.Summary;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.ISummarizable;
import com.verr1.controlcraft.foundation.data.links.StringBoolean;
import com.verr1.controlcraft.foundation.data.links.StringBooleans;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import java.util.stream.IntStream;
import net.minecraft.nbt.CompoundTag;

public class FlexibleGateLinkPort
extends BlockLinkPort
implements ISummarizable {
    public static final int MAX_SIZE = 6;
    private int cachedSize = 2;

    public FlexibleGateLinkPort() {
        super(new FlexibleGate(2));
    }

    public boolean outputMask() {
        return this.gate().outputMask;
    }

    public void setOutputMask(boolean outputMask) {
        this.gate().outputMask = outputMask;
    }

    public boolean isAndGate() {
        return this.gate().isAndGate();
    }

    public int size() {
        return this.gate().n();
    }

    public void setSize(int n) {
        if (n < 2 || n > 6) {
            return;
        }
        if (n == this.size()) {
            return;
        }
        this.cachedSize = n;
        this.recreate();
    }

    public void setAndGate(boolean isAndGate) {
        this.gate().setAndGate(isAndGate);
    }

    public void setMask(String inputName, boolean value) {
        this.gate().setMask(this.in(inputName), value);
    }

    public void setMask(StringBooleans mask) {
        mask.statuses().forEach(sb -> this.setMask(sb.name(), sb.enabled()));
    }

    public StringBooleans getMask() {
        return new StringBooleans(IntStream.range(0, this.n()).mapToObj(i -> new StringBoolean(this.in(i), this.gate().viewMask().get(i))).toList());
    }

    public FlexibleGate gate() {
        return (FlexibleGate)this.__raw();
    }

    @Override
    public NamedComponent create() {
        return this.gate().convertTo(this.cachedSize);
    }

    @Override
    public Summary summary() {
        return CimulinkFactory.F_GATE.summarize(this.gate());
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("gate", this.gate().serialize()).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        FlexibleGate de = FlexibleGate.deserialize(tag.m_128469_("gate"));
        this.setSize(de.n());
        this.gate().setAndGate(de.isAndGate());
        this.gate().setOutputMask(de.outputMask());
        this.gate().setMask(de.viewMask());
        super.deserialize(tag.m_128469_("blp"));
    }
}

