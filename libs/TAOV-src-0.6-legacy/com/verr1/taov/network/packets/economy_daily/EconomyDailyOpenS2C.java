package com.verr1.taov.network.packets.economy_daily;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.items.economy_daily.EconomyDailyScreen;
import java.util.List;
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

public record EconomyDailyOpenS2C(
   TaovMissionData missions, TaovPlayerStatsData playerData, TaovWorldStatsData worldData, List<TaovBattleData> battles, TaovTeamStatisticsData teamStats
) {
   public static void encode(EconomyDailyOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130079_(m.missions.serialize());
      buf.m_130079_(m.playerData.serialize());
      buf.m_130079_(m.worldData.serialize());
      buf.m_130079_(SerializeUtils.ofList(TaovBattleData.SER).serialize(m.battles));
      buf.m_130079_(m.teamStats.serialize());
   }

   public static EconomyDailyOpenS2C decode(FriendlyByteBuf buf) {
      CompoundTag missionsTag = Objects.requireNonNull(buf.m_130260_());
      CompoundTag playerTag = Objects.requireNonNull(buf.m_130260_(), "playerData nbt is null");
      CompoundTag worldTag = Objects.requireNonNull(buf.m_130260_(), "worldData nbt is null");
      CompoundTag battleTag = Objects.requireNonNull(buf.m_130260_(), "battles nbt is null");
      CompoundTag teamTag = Objects.requireNonNull(buf.m_130260_(), "teamStats nbt is null");
      TaovMissionData missions = TaovMissionData.deserialize(missionsTag);
      TaovPlayerStatsData playerData = TaovPlayerStatsData.deserialize(playerTag);
      TaovWorldStatsData worldData = TaovWorldStatsData.deserialize(worldTag);
      List<TaovBattleData> battleDatas = (List<TaovBattleData>)SerializeUtils.ofList(TaovBattleData.SER).deserialize(battleTag);
      TaovTeamStatisticsData teamStats = TaovTeamStatisticsData.deserialize(teamTag);
      return new EconomyDailyOpenS2C(missions, playerData, worldData, battleDatas, teamStats);
   }

   public static void handle(EconomyDailyOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> EconomyDailyOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(EconomyDailyOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         LocalPlayer player = mc.f_91074_;
         if (player != null) {
            mc.m_91152_(new EconomyDailyScreen(m.missions, m.playerData, m.worldData, m.battles, m.teamStats));
         }
      }
   }
}
