package com.verr1.taov.network.packets;

import com.verr1.taov.blocks.forbes_aa.ForbesAAGunBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record ForbesAAGunAimPacket(BlockPos pos, float yaw, float pitch) {
   public static void encode(ForbesAAGunAimPacket packet, FriendlyByteBuf buffer) {
      buffer.m_130064_(packet.pos);
      buffer.writeFloat(packet.yaw);
      buffer.writeFloat(packet.pitch);
   }

   public static ForbesAAGunAimPacket decode(FriendlyByteBuf buffer) {
      return new ForbesAAGunAimPacket(buffer.m_130135_(), buffer.readFloat(), buffer.readFloat());
   }

   public static void handle(ForbesAAGunAimPacket packet, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> {
         ServerPlayer player = context.getSender();
         if (player != null) {
            if (player.m_9236_().m_7702_(packet.pos) instanceof ForbesAAGunBlockEntity gun) {
               gun.setAimFromClient(player, packet.yaw, packet.pitch);
            }
         }
      });
      context.setPacketHandled(true);
   }
}
