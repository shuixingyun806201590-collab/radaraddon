package com.verr1.controlcraft.content.blocks.motor;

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
import net.minecraft.core.Direction.Axis;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent.Context;
import org.joml.Vector3d;

public class DynamicJointMotorBlockEntity extends AbstractDynamicMotor {
   public DynamicJointMotorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
   }

   @Override
   public Direction getServoDirection() {
      Direction facing = (Direction)this.m_58900_().m_61143_(DynamicJointMotorBlock.FACING);
      Boolean align = (Boolean)this.m_58900_().m_61143_(DynamicJointMotorBlock.AXIS_ALONG_FIRST_COORDINATE);
      if (facing.m_122434_() != Axis.X) {
         if (align) {
            return Direction.EAST;
         } else {
            return facing.m_122434_() == Axis.Y ? Direction.SOUTH : Direction.UP;
         }
      } else {
         return align ? Direction.UP : Direction.SOUTH;
      }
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

   @OnlyIn(Dist.CLIENT)
   protected void displayScreen(ServerPlayer player) {
      double t = this.getController().getTarget();
      double v = this.getController().getValue();
      double o = this.getSelfOffset().get(0);
      boolean m = this.getTargetMode() == TargetMode.POSITION;
      boolean c = this.getCheatMode() == CheatMode.NO_REPULSE;
      boolean l = this.isLocked();
      PID pidParams = this.getController().PID();
      BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0)
         .withDouble(t)
         .withDouble(v)
         .withDouble(pidParams.p())
         .withDouble(pidParams.i())
         .withDouble(pidParams.d())
         .withDouble(o)
         .withBoolean(m)
         .withBoolean(c)
         .withBoolean(l)
         .build();
      ControlCraftPackets.sendToPlayer(p, player);
   }

   @Override
   public Direction getAlign() {
      return this.getDirection();
   }

   @Override
   public void handleServer(Context context, BlockBoundServerPacket packet) {
      if (packet.getType() == RegisteredPacketType.SETTING_0) {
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

   @OnlyIn(Dist.CLIENT)
   @Override
   public void handleClient(Context context, BlockBoundClientPacket packet) {
      super.handleClient(context, packet);
      if (packet.getType() == RegisteredPacketType.SYNC_0) {
         double angle = packet.getDoubles().get(0);
         this.clientAngle = (float)angle;
      }
   }
}
