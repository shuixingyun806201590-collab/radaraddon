/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.nbt.CompoundTag
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.packaged;

import com.verr1.controlcraft.content.links.integration.CircuitBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.Circuit;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import com.verr1.controlcraft.foundation.cimulink.game.port.packaged.WrappedLinkPort;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import java.util.List;
import kotlin.Pair;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class CircuitLinkPort
extends WrappedLinkPort<Circuit> {
    @NotNull
    private CircuitNbt nbt = CircuitNbt.EMPTY_CONTEXT;

    public CircuitLinkPort() {
        super(CircuitNbt.EMPTY_CIRCUIT);
    }

    public void load(@Nullable CircuitNbt nbt) throws IllegalArgumentException {
        this.nbt = nbt == null ? CircuitNbt.EMPTY_CONTEXT : nbt;
        this.buildCached();
        this.recreate();
    }

    private void buildCached() {
        try {
            this.cached = this.nbt.buildCircuit();
            this.cachedEnabledInputs = ((Circuit)this.cached).inputNamesValid();
            this.cachedEnabledOutputs = ((Circuit)this.cached).outputs();
        }
        catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("build cached circuit failed: " + e.getMessage() + " suspected: " + String.valueOf(this.nbt));
        }
    }

    public boolean isEmpty() {
        return this.nbt == CircuitNbt.EMPTY_CONTEXT;
    }

    @Override
    protected List<String> inputNamesValid() {
        return this.component().inputNamesValid();
    }

    @Override
    public Circuit component() {
        return (Circuit)this.proxy().plant();
    }

    @Override
    public Factory<Circuit> factory() {
        return CimulinkFactory.CIRCUIT;
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("circuit", this.nbt.serialize()).withCompound("status", CircuitBlockEntity.PAIR_SER.serialize(this.viewStatus())).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        this.load(CircuitNbt.deserialize(tag.m_128469_("circuit")));
        if (tag.m_128441_("status")) {
            this.setStatus((Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>>)((Pair)CircuitBlockEntity.PAIR_SER.deserialize(tag.m_128469_("status"))));
        }
        super.deserialize(tag.m_128469_("blp"));
    }
}

