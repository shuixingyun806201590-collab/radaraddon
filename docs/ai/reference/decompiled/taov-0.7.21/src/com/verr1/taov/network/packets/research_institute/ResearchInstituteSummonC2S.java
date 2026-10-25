package com.verr1.taov.network.packets.research_institute;

import com.verr1.taov.blocks.research_institute.ResearchInstituteBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record ResearchInstituteSummonC2S(BlockPos pos) {
   public static void encode(ResearchInstituteSummonC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
   }

   public static ResearchInstituteSummonC2S decode(FriendlyByteBuf buf) {
      return new ResearchInstituteSummonC2S(buf.m_130135_());
   }

   public static void handle(ResearchInstituteSummonC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            if (sp.m_9236_().m_7702_(m.pos) instanceof ResearchInstituteBlockEntity rbe) {
               rbe.tryGenerateNpcFromTech(sp);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
