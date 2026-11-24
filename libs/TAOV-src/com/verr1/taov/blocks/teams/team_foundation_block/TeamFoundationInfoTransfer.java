package com.verr1.taov.blocks.teams.team_foundation_block;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamHistoricalStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamHistoricalStatisticsStorage;
import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

public record TeamFoundationInfoTransfer(
   int teamLevel, int exp, int teamVault, int researchPoint, double reputation, TaovTeamHistoricalStatisticsData historicalData, boolean noPirates
) {
   public static final Serializer<TeamFoundationInfoTransfer> SER = SerializeUtils.of(
      TeamFoundationInfoTransfer::serialize, TeamFoundationInfoTransfer::deserialize
   );

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("level", SerializeUtils.INT.serialize(this.teamLevel))
         .withCompound("exp", SerializeUtils.INT.serialize(this.exp))
         .withCompound("vault", SerializeUtils.INT.serialize(this.teamVault))
         .withCompound("research_point", SerializeUtils.INT.serialize(this.researchPoint))
         .withCompound("reputation", SerializeUtils.DOUBLE.serialize(this.reputation))
         .withCompound("historical_data", TaovTeamHistoricalStatisticsData.SER.serialize(this.historicalData))
         .withCompound("no_pirates", SerializeUtils.BOOLEAN.serialize(this.noPirates))
         .build();
   }

   public static TeamFoundationInfoTransfer deserialize(CompoundTag tag) {
      return new TeamFoundationInfoTransfer(
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("level")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("exp")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("vault")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("research_point")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("reputation")),
         (TaovTeamHistoricalStatisticsData)TaovTeamHistoricalStatisticsData.SER.deserialize(tag.m_128469_("historical_data")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("no_pirates"))
      );
   }

   public static TeamFoundationInfoTransfer createNew(String teamKey, ServerLevel serverLevel) {
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(serverLevel);
      TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(serverLevel);
      TaovTeamTechStorage techStorage = TaovTeamTechStorage.get(serverLevel);
      TaovTeamHistoricalStatisticsStorage historicalStorage = TaovTeamHistoricalStatisticsStorage.get(serverLevel);
      TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
      TaovTeamVaultData vaultData = vaultStorage.getOrCreate(teamKey);
      TaovTeamTechTreeData techData = techStorage.getOrCreate(teamKey);
      TaovTeamHistoricalStatisticsData historicalData = historicalStorage.getOrCreate(teamKey);
      return new TeamFoundationInfoTransfer(
         playerData.playerLevel,
         (int)playerData.experience,
         vaultData.vault,
         techData.research_points,
         playerData.reputation,
         historicalData,
         playerData.noPirates
      );
   }
}
