package com.verr1.taov.network.packets;

import com.verr1.taov.blocks.forbes_aa.ForbesAAGunBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record ForbesAAGunTriggerPacket(BlockPos pos, boolean triggerHeld) {
   public static void encode(ForbesAAGunTriggerPacket packet, FriendlyByteBuf buffer) {
      buffer.m_130064_(packet.pos);
      buffer.writeBoolean(packet.triggerHeld);
   }

   public static ForbesAAGunTriggerPacket decode(FriendlyByteBuf buffer) {
      return new ForbesAAGunTriggerPacket(buffer.m_130135_(), buffer.readBoolean());
   }

   public static void handle(ForbesAAGunTriggerPacket packet, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> {
         ServerPlayer player = context.getSender();
         if (player != null) {
            if (player.m_9236_().m_7702_(packet.pos) instanceof ForbesAAGunBlockEntity gun) {
               gun.setTriggerFromClient(player, packet.triggerHeld);
            }
         }
      });
      context.setPacketHandled(true);
   }
}
