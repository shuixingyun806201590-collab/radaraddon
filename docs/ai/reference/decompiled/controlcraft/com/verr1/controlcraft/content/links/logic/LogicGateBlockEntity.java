/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.links.logic;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.content.links.logic.LogicGateBlock;
import com.verr1.controlcraft.foundation.cimulink.game.port.digital.GateLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GateTypes;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class LogicGateBlockEntity
extends CimulinkBlockEntity<GateLinkPort> {
    public static final NetworkKey GATE_TYPE = NetworkKey.create("gate_type");

    @Override
    protected GateLinkPort create() {
        return new GateLinkPort();
    }

    public LogicGateBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.buildRegistry(GATE_TYPE).withBasic(SerializePort.of(() -> (GateTypes)((GateLinkPort)this.linkPort()).getCurrentType(), this::setCurrentType, SerializeUtils.ofEnum(GateTypes.class))).withClient(ClientBuffer.ofEnum(GateTypes.class)).runtimeOnly().register();
    }

    public void setCurrentType(GateTypes t) {
        ((GateLinkPort)this.linkPort()).setCurrentType(t);
        MinecraftUtils.updateBlockState(this.f_58857_, this.m_58899_(), (BlockState)this.m_58900_().m_61124_(LogicGateBlock.TYPE, (Comparable)((Object)t)));
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.syncForNear(false, GATE_TYPE);
    }

    public GateTypes readClientGateType() {
        return this.handler().readClientBuffer(GATE_TYPE, GateTypes.class);
    }
}

