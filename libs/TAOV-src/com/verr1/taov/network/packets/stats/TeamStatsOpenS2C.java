package com.verr1.taov.network.packets.stats;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.stats.gui.TeamStatsScreen;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record TeamStatsOpenS2C(Map<String, TaovTeamStatisticsData> stats, Map<String, String> nickNames) {
   public static void encode(TeamStatsOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130079_(SerializeUtils.ofMap(SerializeUtils.STRING, TaovTeamStatisticsData.SER).serialize(m.stats));
      buf.m_130079_(SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.STRING).serialize(m.nickNames));
   }

   public static TeamStatsOpenS2C decode(FriendlyByteBuf buf) {
      CompoundTag statsTag = Objects.requireNonNull(buf.m_130260_(), "stats nbt is null");
      CompoundTag nickTag = Objects.requireNonNull(buf.m_130260_(), "nickData nbt is null");
      Map<String, TaovTeamStatisticsData> stats = (Map<String, TaovTeamStatisticsData>)SerializeUtils.ofMap(SerializeUtils.STRING, TaovTeamStatisticsData.SER)
         .deserialize(statsTag);
      Map<String, String> nickNames = (Map<String, String>)SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.STRING).deserialize(nickTag);
      return new TeamStatsOpenS2C(stats, nickNames);
   }

   public static void handle(TeamStatsOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> TeamStatsOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(TeamStatsOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         LocalPlayer player = mc.f_91074_;
         if (player != null) {
            mc.m_91152_(new TeamStatsScreen(m.stats, m.nickNames));
         }
      }
   }
}
