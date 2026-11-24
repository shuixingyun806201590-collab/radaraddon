package com.verr1.taov.network.packets.recruitment_station;

import com.verr1.taov.blocks.recruitment_station.RecruitmentStationBlockEntity;
import com.verr1.taov.entities.npcs.crew.RecruitableCrew;
import com.verr1.taov.network.TaovNetworks;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record RecruitStationRecruitC2S(BlockPos pos, int crewIndex) {
   public static void encode(RecruitStationRecruitC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeInt(m.crewIndex);
   }

   public static RecruitStationRecruitC2S decode(FriendlyByteBuf buf) {
      return new RecruitStationRecruitC2S(buf.m_130135_(), buf.readInt());
   }

   public static void handle(RecruitStationRecruitC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof RecruitmentStationBlockEntity rbe) {
               int index = m.crewIndex;
               if (index >= 0 && index < rbe.recruitableCrew.size()) {
                  RecruitableCrew target = rbe.recruitableCrew.get(index);
                  boolean success = rbe.payAndRecruit(target.crewProperties, player, target.price);
                  if (success) {
                     rbe.recruitableCrew.remove(index);
                     rbe.m_6596_();
                  }

                  TaovNetworks.openRecruitStationTo(player, rbe.m_58899_(), rbe.recruitableCrew);
               }
            }
         }
      });
      c.setPacketHandled(true);
   }
}
