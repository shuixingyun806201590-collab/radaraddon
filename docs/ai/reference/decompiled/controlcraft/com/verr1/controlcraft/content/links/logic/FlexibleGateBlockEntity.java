/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 */
package com.verr1.controlcraft.content.links.logic;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.content.links.logic.FlexibleGateBlock;
import com.verr1.controlcraft.foundation.cimulink.game.port.digital.FlexibleGateLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GateTypes;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.links.StringBooleans;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public class FlexibleGateBlockEntity
extends CimulinkBlockEntity<FlexibleGateLinkPort> {
    public static final NetworkKey AND = NetworkKey.create("is_and");
    public static final NetworkKey OUTPUT_MASK = NetworkKey.create("output_mask");
    public static final NetworkKey STATUS = NetworkKey.create("flexible_gate_status");
    public static final NetworkKey ADD_PORT = NetworkKey.create("add_flexible_port");
    public static final NetworkKey REMOVE_PORT = NetworkKey.create("remove_flexible_port");

    public FlexibleGateBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.buildRegistry(AND).withBasic(SerializePort.of(this::getGateType, this::setGateType, SerializeUtils.ofEnum(GateTypes.class))).withClient(ClientBuffer.ofEnum(GateTypes.class)).register();
        this.buildRegistry(OUTPUT_MASK).withBasic(SerializePort.of(() -> ((FlexibleGateLinkPort)this.linkPort()).outputMask(), a -> ((FlexibleGateLinkPort)this.linkPort()).setOutputMask((boolean)a), SerializeUtils.BOOLEAN)).withClient(ClientBuffer.BOOLEAN.get()).register();
        this.buildRegistry(STATUS).withBasic(SerializePort.of(() -> ((FlexibleGateLinkPort)this.linkPort()).getMask(), a -> ((FlexibleGateLinkPort)this.linkPort()).setMask((StringBooleans)a), StringBooleans.SERIALIZER)).withClient(new ClientBuffer<StringBooleans>(StringBooleans.SERIALIZER, StringBooleans.class)).register();
        this.panel().registerUnit(ADD_PORT, this::addPort);
        this.panel().registerUnit(REMOVE_PORT, this::removePort);
    }

    public void setAnd(boolean isAnd) {
        ((FlexibleGateLinkPort)this.linkPort()).setAndGate(isAnd);
        MinecraftUtils.updateBlockState(this.m_58904_(), this.m_58899_(), (BlockState)this.m_58900_().m_61124_((Property)FlexibleGateBlock.IS_AND, (Comparable)Boolean.valueOf(isAnd)));
    }

    public boolean isAnd() {
        return ((FlexibleGateLinkPort)this.linkPort()).isAndGate();
    }

    public GateTypes getGateType() {
        return ((FlexibleGateLinkPort)this.linkPort()).isAndGate() ? GateTypes.AND : GateTypes.OR;
    }

    public void setGateType(GateTypes type) {
        if (type == GateTypes.AND) {
            this.setAnd(true);
        } else if (type == GateTypes.OR) {
            this.setAnd(false);
        }
    }

    public void addPort() {
        ((FlexibleGateLinkPort)this.linkPort()).setSize(((FlexibleGateLinkPort)this.linkPort()).size() + 1);
    }

    public void removePort() {
        ((FlexibleGateLinkPort)this.linkPort()).setSize(((FlexibleGateLinkPort)this.linkPort()).size() - 1);
    }

    @Override
    protected FlexibleGateLinkPort create() {
        return new FlexibleGateLinkPort();
    }
}

