package com.verr1.taov.network.packets.research_institute;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.research_institute.ResearchInstituteBlockEntity;
import com.verr1.taov.blocks.research_institute.ResearchInstituteScreen;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record ResearchInstituteOpenS2C(
   BlockPos pos, Map<Long, AbstractTechUnit> tree, String team, TaovTeamTechTreeData teamTech, String treeName, int playerLevel
) {
   public static void encode(ResearchInstituteOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(SerializeUtils.ofMap(SerializeUtils.LONG, AbstractTechUnit.SER).serialize(m.tree));
      buf.m_130070_(m.team);
      buf.m_130079_(TaovTeamTechTreeData.SER.serialize(m.teamTech));
      buf.m_130070_(m.treeName);
      buf.writeInt(m.playerLevel);
   }

   public static ResearchInstituteOpenS2C decode(FriendlyByteBuf buf) {
      return new ResearchInstituteOpenS2C(
         buf.m_130135_(),
         (Map<Long, AbstractTechUnit>)SerializeUtils.ofMap(SerializeUtils.LONG, AbstractTechUnit.SER).deserialize(buf.m_130260_()),
         buf.m_130277_(),
         (TaovTeamTechTreeData)TaovTeamTechTreeData.SER.deserialize(buf.m_130260_()),
         buf.m_130277_(),
         buf.readInt()
      );
   }

   public static void handle(ResearchInstituteOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ResearchInstituteOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(ResearchInstituteOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         ClientLevel level = mc.f_91073_;
         if (level != null) {
            if (level.m_7702_(m.pos) instanceof ResearchInstituteBlockEntity rbe) {
               mc.m_91152_(new ResearchInstituteScreen(m.pos, m.tree, m.team, m.teamTech, m.treeName, m.playerLevel));
            }
         }
      }
   }
}
