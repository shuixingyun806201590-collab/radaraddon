/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.contraptions.behaviour.MovementBehaviour
 *  com.simibubi.create.content.contraptions.behaviour.MovementContext
 *  com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
 *  com.simibubi.create.content.kinetics.base.DirectionalKineticBlock
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.core.Position
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraft.world.phys.Vec3
 *  org.valkyrienskies.core.api.ships.Ship
 */
package com.verr1.controlcraft.content.blocks.spatial;

import com.simibubi.create.content.contraptions.behaviour.MovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlock;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.logical.LogicalActorSpatial;
import com.verr1.controlcraft.foundation.managers.SpatialLinkManager;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.VSGetterUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.core.api.ships.Ship;

public class SpatialMovementBehavior
implements MovementBehaviour {
    public Direction getAlign(BlockState state) {
        return (Direction)state.m_61143_((Property)DirectionalKineticBlock.FACING);
    }

    public Direction getForward(BlockState state) {
        boolean isFlipped = (Boolean)state.m_61143_((Property)SpatialAnchorBlock.FLIPPED);
        return isFlipped ? this.getVerticalUnflipped(state).m_122424_() : this.getVerticalUnflipped(state);
    }

    public Direction getVerticalUnflipped(BlockState state) {
        Direction facing = (Direction)state.m_61143_((Property)DirectionalKineticBlock.FACING);
        Boolean align = (Boolean)state.m_61143_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        if (facing.m_122434_() != Direction.Axis.X) {
            if (align.booleanValue()) {
                return Direction.EAST;
            }
            return facing.m_122434_() == Direction.Axis.Y ? Direction.SOUTH : Direction.UP;
        }
        if (align.booleanValue()) {
            return Direction.UP;
        }
        return Direction.SOUTH;
    }

    public long getServerShipID(Vec3 p, ServerLevel level) {
        return VSGetterUtils.getLoadedServerShip(level, BlockPos.m_274446_((Position)p)).map(Ship::getId).orElse(-1L);
    }

    public long getProtocol(MovementContext context) {
        return context.blockEntityData.m_128454_("protocol");
    }

    public String getDimensionID(ServerLevel level) {
        return ValkyrienSkies.getDimensionId((Level)level);
    }

    public BlockPos getOriginalBlockPos(MovementContext context) {
        int x = context.blockEntityData.m_128451_("x");
        int y = context.blockEntityData.m_128451_("y");
        int z = context.blockEntityData.m_128451_("z");
        return new BlockPos(x, y, z);
    }

    public LogicalActorSpatial getLogicalActorSpatial(MovementContext context) {
        return new LogicalActorSpatial(WorldBlockPos.of(context.world, BlockPos.m_274446_((Position)context.position)), this.getAlign(context.state), this.getForward(context.state), this.getServerShipID(context.position, (ServerLevel)context.world), this.getDimensionID((ServerLevel)context.world), this.getProtocol(context), this.getOriginalBlockPos(context), context.rotation, context.position);
    }

    public void activate(MovementContext context) {
        SpatialLinkManager.activate(this.getLogicalActorSpatial(context));
    }

    public void tick(MovementContext context) {
        if (context.world.f_46443_) {
            return;
        }
        if (!this.isActive(context)) {
            return;
        }
        this.activate(context);
    }
}

