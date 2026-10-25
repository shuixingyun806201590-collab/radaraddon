/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.links.integration;

import com.verr1.controlcraft.content.links.integration.WirelessIntegrationBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.Circuit;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import com.verr1.controlcraft.foundation.cimulink.game.port.packaged.CircuitLinkPort;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import java.util.List;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class CircuitBlockEntity
extends WirelessIntegrationBlockEntity<Circuit, CircuitLinkPort> {
    public CircuitBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    @Override
    protected CircuitLinkPort create() {
        return new CircuitLinkPort();
    }

    public void loadCircuit(CircuitNbt nbt) throws IllegalArgumentException {
        Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>> savedStatus = ((CircuitLinkPort)this.linkPort()).viewStatus();
        boolean shouldOpen = ((CircuitLinkPort)this.linkPort()).isEmpty();
        ((CircuitLinkPort)this.linkPort()).load(nbt);
        ((CircuitLinkPort)this.linkPort()).setStatus(savedStatus);
        if (shouldOpen) {
            ((CircuitLinkPort)this.linkPort()).setToAllOpen();
        }
        this.updateIOName();
        this.m_6596_();
    }
}

