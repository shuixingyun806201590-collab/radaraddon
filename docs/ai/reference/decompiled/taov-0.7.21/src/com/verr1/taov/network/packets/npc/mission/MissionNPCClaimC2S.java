package com.verr1.taov.network.packets.npc.mission;

import com.verr1.taov.entities.npcs.mission_npc.MissionNpc;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record MissionNPCClaimC2S(int entityId, int index) {
   public static void encode(MissionNPCClaimC2S m, FriendlyByteBuf buf) {
      buf.writeInt(m.entityId);
      buf.writeInt(m.index);
   }

   public static MissionNPCClaimC2S decode(FriendlyByteBuf buf) {
      return new MissionNPCClaimC2S(buf.readInt(), buf.readInt());
   }

   public static void handle(MissionNPCClaimC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            ServerLevel level = sp.m_284548_();
            if (level.m_6815_(m.entityId) instanceof MissionNpc npc) {
               if (!npc.m_6084_()) {
                  return;
               }

               if (sp.m_20280_(npc) > 128.0) {
                  return;
               }

               npc.claimMission(sp, m.index);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
