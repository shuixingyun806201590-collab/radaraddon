package com.verr1.taov.network.packets;

import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.taov.blocks.gun.machine.MachineGunBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent.Context;

public record MachineGunRenamePacket(BlockPos pos, String name) {
   private static final int MAX_NAME_LENGTH = 64;

   public static void encode(MachineGunRenamePacket packet, FriendlyByteBuf buffer) {
      buffer.m_130064_(packet.pos);
      buffer.m_130072_(packet.name, 64);
   }

   public static MachineGunRenamePacket decode(FriendlyByteBuf buffer) {
      return new MachineGunRenamePacket(buffer.m_130135_(), buffer.m_130136_(64));
   }

   public static void handle(MachineGunRenamePacket packet, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(
         () -> {
            ServerPlayer player = context.getSender();
            if (player != null && !(player.m_20238_(Vec3.m_82512_(packet.pos)) > 64.0)) {
               BlockEntityGetter.getLevelBlockEntityAt(player.m_9236_(), packet.pos, MachineGunBlockEntity.class)
                  .ifPresent(blockEntity -> blockEntity.updateDeviceName(packet.name));
            }
         }
      );
      context.setPacketHandled(true);
   }
}
