package com.verr1.taov.network.packets.recruitment_station;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.recruitment_station.RecruitmentStationScreen;
import com.verr1.taov.entities.npcs.crew.RecruitableCrew;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record RecruitStationOpenS2C(BlockPos pos, List<RecruitableCrew> crew) {
   public static void encode(RecruitStationOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(SerializeUtils.ofList(RecruitableCrew.SER).serialize(m.crew));
   }

   public static RecruitStationOpenS2C decode(FriendlyByteBuf buf) {
      return new RecruitStationOpenS2C(buf.m_130135_(), (List<RecruitableCrew>)SerializeUtils.ofList(RecruitableCrew.SER).deserialize(buf.m_130260_()));
   }

   public static void handle(RecruitStationOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> RecruitStationOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(RecruitStationOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null) {
            if (mc.f_91080_ instanceof RecruitmentStationScreen screen) {
               screen.refresh(m.crew);
            } else {
               mc.m_91152_(new RecruitmentStationScreen(m.pos, m.crew));
            }
         }
      }
   }
}
