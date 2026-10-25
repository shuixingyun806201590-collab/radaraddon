/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.base.KineticBlockEntity
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.BlockStateProperties
 *  net.minecraft.world.level.block.state.properties.Property
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.blocks.kinetic.proxy;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.api.IKineticPeripheral;
import com.verr1.controlcraft.foundation.api.delegate.IKineticDevice;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.NotNull;

public class KineticProxyBlockEntity
extends KineticBlockEntity {
    public KineticProxyBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    @NotNull
    public Direction getDirection() {
        if (this.m_58900_().m_61138_((Property)BlockStateProperties.f_61372_)) {
            return (Direction)this.m_58900_().m_61143_((Property)BlockStateProperties.f_61372_);
        }
        return Direction.UP;
    }

    private BlockPos getAttachmentPos() {
        return this.m_58899_().m_121945_(this.getDirection());
    }

    private Optional<IKineticPeripheral> getAttached() {
        return BlockEntityGetter.INSTANCE.getCachedBlockEntityAt(WorldBlockPos.of(this.f_58857_, this.getAttachmentPos()).globalPos(), IKineticDevice.class).map(IKineticDevice::peripheral);
    }

    public void onSpeedChanged(float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        this.getAttached().ifPresent(p -> p.onSpeedChanged(new IKineticPeripheral.KineticContext(this.speed, previousSpeed, this.sequenceContext)));
    }
}

