package com.verr1.controlcraft.content.blocks.motor;

import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent.Context;
import org.joml.Vector3d;

public class KinematicRevoluteMotorBlockEntity extends AbstractKinematicMotor {
   public KinematicRevoluteMotorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
   }

   @Override
   public Direction getServoDirection() {
      return (Direction)this.m_58900_().m_61143_(DynamicRevoluteMotorBlock.FACING);
   }

   @Override
   public BlockPos getAssembleBlockPos() {
      return this.m_58899_().m_121945_((Direction)this.m_58900_().m_61143_(DynamicRevoluteMotorBlock.FACING));
   }

   @Override
   public Vector3d getRotationCenterPosJOML() {
      Vector3d center = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_121945_(this.getDirection()).m_252807_());
      return center.add(this.getSelfOffset());
   }

   public void displayScreen(ServerPlayer player) {
      double t = this.getController().getControlTarget();
      double v = this.getServoAngle();
      double o = this.getSelfOffset().get(0);
      double c = this.getCompliance();
      BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0)
         .withDouble(t)
         .withDouble(v)
         .withDouble(o)
         .withDouble(c)
         .build();
      ControlCraftPackets.sendToPlayer(p, player);
   }

   @Override
   public void handleServer(Context context, BlockBoundServerPacket packet) {
      if (packet.getType() == RegisteredPacketType.SETTING_0) {
      }

      if (packet.getType() == RegisteredPacketType.SETTING_1) {
         this.getController().setControlTarget(packet.getDoubles().get(0));
         this.setCompliance(packet.getDoubles().get(2));
      }

      if (packet.getType() == RegisteredPacketType.TOGGLE_0) {
         this.setTargetMode(this.getTargetMode() == TargetMode.VELOCITY ? TargetMode.POSITION : TargetMode.VELOCITY);
      }
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void handleClient(Context context, BlockBoundClientPacket packet) {
      if (packet.getType() == RegisteredPacketType.SYNC_0) {
         double angle = packet.getDoubles().get(0);
         this.clientAngle = (float)angle;
      }
   }
}
