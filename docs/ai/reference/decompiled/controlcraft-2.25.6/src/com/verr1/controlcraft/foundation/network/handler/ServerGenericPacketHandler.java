package com.verr1.controlcraft.foundation.network.handler;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.api.operatable.IConstraintHolder;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.executor.executables.FaceAlignmentSchedule;
import com.verr1.controlcraft.foundation.managers.ConstraintCenter;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent.Context;

public class ServerGenericPacketHandler {
   public static void dispatchPacket(GenericServerPacket packet, Context context) {
      switch (packet.getType()) {
         case DESTROY_CONSTRAIN:
            handleDestroyConstraints(packet, context);
            break;
         case DESTROY_ALL_CONSTRAIN:
            handleDestroyAllConstraints(packet, context);
            break;
         case BRUTE_CONNECT:
            handleBruteConnect(packet, context);
            break;
         case CONNECT:
            handleConnect(packet, context);
            break;
         case DELINK:
            handleDelink(packet, context);
      }
   }

   public static void handleDelink(GenericServerPacket packet, Context context) {
      BlockPos pos = BlockPos.m_122022_(packet.getLongs().get(0));
      String portName = packet.getUtf8s().get(0);
      boolean isInput = packet.getBooleans().get(0);
      if (context.getSender() != null) {
         ServerLevel level = context.getSender().m_284548_();
         BlockLinkPort.of(WorldBlockPos.of(level, pos)).ifPresent(blp -> {
            try {
               if (isInput) {
                  blp.disconnectInput(portName);
               } else {
                  blp.disconnectOutput(portName);
               }
            } catch (IllegalArgumentException var5x) {
               context.getSender().m_213846_(Component.m_237113_(var5x.getMessage()));
            }
         });
         BlockEntityGetter.INSTANCE.getBlockEntityAt(WorldBlockPos.of(level, pos), CimulinkBlockEntity.class).ifPresent(BlockEntity::m_6596_);
      }
   }

   public static void handleBruteConnect(GenericServerPacket packet, Context context) {
      BlockPos basePos = BlockPos.m_122022_(packet.getLongs().get(0));
      Direction baseAlign = Direction.values()[packet.getLongs().get(1).intValue()];
      Direction baseForward = Direction.values()[packet.getLongs().get(2).intValue()];
      BlockPos slavePos = BlockPos.m_122022_(packet.getLongs().get(3));
      Direction slaveAlign = Direction.values()[packet.getLongs().get(4).intValue()];
      Direction slaveForward = Direction.values()[packet.getLongs().get(5).intValue()];
      Optional.ofNullable(context.getSender())
         .map(e -> BlockEntityGetter.getLevelBlockEntityAt(e.m_284548_(), basePos, IBruteConnectable.class))
         .map(Optional::orElseThrow)
         .ifPresent(b -> b.bruteDirectionalConnectWith(slavePos, slaveAlign, slaveForward));
   }

   public static void handleConnect(GenericServerPacket packet, Context context) {
      try {
         BlockPos basePos = BlockPos.m_122022_(packet.getLongs().get(0));
         Direction baseAlign = Direction.values()[packet.getLongs().get(1).intValue()];
         Direction baseForward = Direction.values()[packet.getLongs().get(2).intValue()];
         BlockPos slavePos = BlockPos.m_122022_(packet.getLongs().get(3));
         Direction slaveAlign = Direction.values()[packet.getLongs().get(4).intValue()];
         Direction slaveForward = Direction.values()[packet.getLongs().get(5).intValue()];
         Direction slaveTaskAlign = Direction.values()[packet.getLongs().get(6).intValue()];
         Direction slaveTaskForward = Direction.values()[packet.getLongs().get(7).intValue()];
         Runnable expiredTask = () -> Optional.ofNullable(context.getSender())
               .map(ex -> BlockEntityGetter.getLevelBlockEntityAt(ex.m_284548_(), basePos, IBruteConnectable.class))
               .map(Optional::orElseThrow)
               .ifPresent(b -> b.bruteDirectionalConnectWith(slavePos, slaveAlign, slaveForward));
         Optional.ofNullable(context.getSender())
            .<ServerLevel>map(ServerPlayer::m_284548_)
            .map(
               level -> new FaceAlignmentSchedule.builder(basePos, baseAlign, slavePos, slaveTaskAlign, level)
                     .withGivenXForward(baseForward)
                     .withGivenYForward(slaveTaskForward)
                     .withTimeBeforeExpired(10)
                     .withOnExpiredTask(expiredTask)
                     .build()
            )
            .ifPresent(ControlCraftServer.SERVER_EXECUTOR::execute);
      } catch (IndexOutOfBoundsException var11) {
         ControlCraft.LOGGER.info("Invalid packet of wrong Direction enum index received");
      }
   }

   public static void handleDestroyAllConstraints(GenericServerPacket packet, Context context) {
      BlockPos pos = BlockPos.m_122022_(packet.getLongs().get(0));
      Optional.ofNullable(context.getSender())
         .<Level>map(Entity::m_9236_)
         .filter(ServerLevel.class::isInstance)
         .map(ServerLevel.class::cast)
         .ifPresent(serverLevel -> ConstraintCenter.destroyAllConstrains(serverLevel, pos));
   }

   public static void handleDestroyConstraints(GenericServerPacket packet, Context context) {
      BlockPos pos = BlockPos.m_122022_(packet.getLongs().get(0));
      Optional.ofNullable(context.getSender())
         .map(e -> BlockEntityGetter.getLevelBlockEntityAt(e.m_284548_(), pos, IConstraintHolder.class))
         .map(Optional::orElseThrow)
         .ifPresent(IConstraintHolder::destroyConstraints);
   }
}
