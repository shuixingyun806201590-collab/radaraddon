package com.verr1.taov.network.packets.research_institute;

import com.verr1.taov.blocks.research_institute.ResearchInstituteBlockEntity;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.util.TaovTeamUtils;
import com.verr1.taov.util.TaovTechTreeUtils;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record ResearchInstituteResearchC2S(BlockPos pos, AbstractTechUnit techUnit, String techKey) {
   public static void encode(ResearchInstituteResearchC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(AbstractTechUnit.SER.serialize(m.techUnit));
      buf.m_130070_(m.techKey);
   }

   public static ResearchInstituteResearchC2S decode(FriendlyByteBuf buf) {
      return new ResearchInstituteResearchC2S(buf.m_130135_(), (AbstractTechUnit)AbstractTechUnit.SER.deserialize(buf.m_130260_()), buf.m_130277_());
   }

   public static void handle(ResearchInstituteResearchC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            if (sp.m_9236_().m_7702_(m.pos) instanceof ResearchInstituteBlockEntity rbe) {
               String playerKey = TaovTeamUtils.getPlayerDataKey(sp);
               TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(sp.m_284548_());
               TaovPlayerStatsData playerStatsData = playerStatsStorage.getOrCreate(playerKey);
               boolean var8 = TaovTechTreeUtils.attemptResearch(m.techUnit, sp.m_284548_(), playerKey, m.techKey, playerStatsData.playerLevel);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
