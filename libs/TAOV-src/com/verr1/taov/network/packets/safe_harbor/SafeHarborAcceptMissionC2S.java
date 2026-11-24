package com.verr1.taov.network.packets.safe_harbor;

import com.verr1.taov.blocks.safe_harbor.SafeHarborBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record SafeHarborAcceptMissionC2S(BlockPos pos, int missionIndex) {
   public static void encode(SafeHarborAcceptMissionC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeInt(m.missionIndex);
   }

   public static SafeHarborAcceptMissionC2S decode(FriendlyByteBuf buf) {
      return new SafeHarborAcceptMissionC2S(buf.m_130135_(), buf.readInt());
   }

   public static void handle(SafeHarborAcceptMissionC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof SafeHarborBlockEntity harbor) {
               harbor.acceptMission(player, m.missionIndex);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
