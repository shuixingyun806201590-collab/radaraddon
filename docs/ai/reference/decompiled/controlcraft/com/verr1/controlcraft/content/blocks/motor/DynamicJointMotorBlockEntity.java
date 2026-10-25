/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.network.NetworkEvent$Context
 *  org.joml.Vector3d
 */
package com.verr1.controlcraft.content.blocks.motor;

import com.verr1.controlcraft.content.blocks.motor.AbstractDynamicMotor;
import com.verr1.controlcraft.content.blocks.motor.DynamicJointMotorBlock;
import com.verr1.controlcraft.foundation.data.control.PID;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.descriptive.CheatMode;
import com.verr1.controlcraft.foundation.type.descriptive.LockMode;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent;
import org.joml.Vector3d;

public class DynamicJointMotorBlockEntity
extends AbstractDynamicMotor {
    public DynamicJointMotorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public Direction getServoDirection() {
        Direction facing = (Direction)this.m_58900_().m_61143_((Property)DynamicJointMotorBlock.FACING);
        Boolean align = (Boolean)this.m_58900_().m_61143_((Property)DynamicJointMotorBlock.AXIS_ALONG_FIRST_COORDINATE);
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

    @Override
    public BlockPos getAssembleBlockPos() {
        return this.m_58899_().m_5484_(this.getDirection(), 1);
    }

    @Override
    public Vector3d getRotationCenterPosJOML() {
        Vector3d center = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_121945_(this.getDirection()).m_252807_());
        return center.add(this.getSelfOffset());
    }

    @Override
    public void tickServer() {
        super.tickServer();
    }

    @OnlyIn(value=Dist.CLIENT)
    protected void displayScreen(ServerPlayer player) {
        double t = this.getController().getTarget();
        double v = this.getController().getValue();
        double o = this.getSelfOffset().get(0);
        boolean m = this.getTargetMode() == TargetMode.POSITION;
        boolean c = this.getCheatMode() == CheatMode.NO_REPULSE;
        boolean l = this.isLocked();
        PID pidParams = this.getController().PID();
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0).withDouble(t).withDouble(v).withDouble(pidParams.p()).withDouble(pidParams.i()).withDouble(pidParams.d()).withDouble(o).withBoolean(m).withBoolean(c).withBoolean(l).build();
        ControlCraftPackets.sendToPlayer(p, player);
    }

    @Override
    public Direction getAlign() {
        return this.getDirection();
    }

    @Override
    public void handleServer(NetworkEvent.Context context, BlockBoundServerPacket packet) {
        if (packet.getType() == RegisteredPacketType.SETTING_0) {
            // empty if block
        }
        if (packet.getType() == RegisteredPacketType.TOGGLE_0) {
            this.setCheatMode(this.cheatMode == CheatMode.NONE ? CheatMode.NO_REPULSE : CheatMode.NONE);
        }
        if (packet.getType() == RegisteredPacketType.TOGGLE_1) {
            this.setReverseCreateInput(!this.reverseCreateInput);
        }
        if (packet.getType() == RegisteredPacketType.TOGGLE_2) {
            this.setLockMode(this.lockMode == LockMode.ON ? LockMode.OFF : LockMode.ON);
        }
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void handleClient(NetworkEvent.Context context, BlockBoundClientPacket packet) {
        super.handleClient(context, packet);
        if (packet.getType() == RegisteredPacketType.SYNC_0) {
            double angle = packet.getDoubles().get(0);
            this.clientAngle = (float)angle;
        }
    }
}

