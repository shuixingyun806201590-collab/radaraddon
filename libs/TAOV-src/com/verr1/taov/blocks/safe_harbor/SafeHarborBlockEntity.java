package com.verr1.taov.blocks.safe_harbor;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.Config;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovMissionStorage;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.reward.SafeSpotUpgradeMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.foundation.data.mission.task.DestroyShipMissionTask;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMissionUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class SafeHarborBlockEntity extends TaovBlockEntityBase {
   private int safeRange = 210;
   private String name = "default name";
   private int harborLevel = 1;
   public int days = 0;
   public List<TaovMissionUnit> missions = new ArrayList<>();

   public SafeHarborBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::safeRange, this::setSafeRange, TaovNetKeys.SAFE_RANGE);
      this.registerString(this::name, this::setName, TaovNetKeys.NAME);
      this.panel().registerUnit(TaovNetKeys.SET_HARBOR, this::setSafeHarbor);
      this.registerInt(this::harborLevel, this::setHarborLevel, TaovNetKeys.HARBOR_LEVEL);
      this.registerInt(this::days, this::setDays, TaovNetKeys.DAYS);
      this.registerSynchronizable(this::missions, this::setMissions, SerializeUtils.ofList(TaovMissionUnit.SER), TaovNetKeys.MISSIONS);
   }

   public void setSafeHarbor() {
      if (!this.isOnShip()) {
         TaovSafeSpotStorage storage = TaovSafeSpotStorage.get(this.level());
         BlockPos pos = this.m_58899_();
         TaovSafeSpotData existData = storage.get(pos);
         if (existData != null) {
            this.safeRange = existData.range;
         } else {
            TaovSafeSpotData data = TaovSafeSpotData.getDefault();
            data.name = this.name;
            data.range = this.safeRange;
            data.pos = pos;
            storage.put(pos, data);
         }
      }
   }

   public void updateRange(int range, TaovSafeSpotData data) {
      this.safeRange = range;
      data.range = range;
      TaovSafeSpotStorage.get(this.level()).m_77762_();
   }

   public void initializeServer() {
      super.initializeServer();
      Optional<TaovSafeSpotData> safespotOption = TaovIslandUtils.getSafespotAt(this.m_58899_(), this.level());
      if (safespotOption.isEmpty()) {
         this.setSafeHarbor();
      } else {
         this.setSafeRange(safespotOption.get().range);
      }
   }

   public void refreshOnDayChange() {
      int day = TaovWorldStatsStorage.get(this.level()).getDays();
      if (day != this.days) {
         this.days = day;
         Optional<TaovSafeSpotData> safeSpotOption = TaovIslandUtils.getSafespotAt(this.m_58899_(), this.level());
         if (!safeSpotOption.isEmpty()) {
            this.missions.clear();
            TaovSafeSpotData safeSpotData = safeSpotOption.get();
            int hLevel = safeSpotData.harborLevel;
            if (safeSpotData.upgradeProgress < 0.99) {
               this.missions.addAll(TaovMissionUtils.rollMissionsFromPool("taov_core:safespot", hLevel, 3, this.level(), this.m_58899_()));
            } else {
               if (hLevel >= 5) {
                  return;
               }

               TaovMissionUnit mission = TaovMissionUnit.getDefault();
               mission.tasks.add(DestroyShipMissionTask.of(hLevel * 3 + 1, (double)(14 * hLevel + 18)));
               mission.rewards.add(SafeSpotUpgradeMissionReward.of(hLevel + 1, this.m_58899_()));
               this.missions.add(mission);
            }
         }
      }
   }

   public int safeRange() {
      return this.safeRange;
   }

   public void setSafeRange(int safeRange) {
      this.safeRange = safeRange;
   }

   public String name() {
      return this.name;
   }

   public void setName(String name) {
      this.name = name;
   }

   @Override
   public void lazyTickServer() {
   }

   public int harborLevel() {
      return this.harborLevel;
   }

   public void setHarborLevel(int harborLevel) {
      this.harborLevel = harborLevel;
   }

   public int days() {
      return this.days;
   }

   public void setDays(int days) {
      this.days = days;
   }

   public List<TaovMissionUnit> missions() {
      return this.missions;
   }

   public void setMissions(List<TaovMissionUnit> missions) {
      this.missions = missions;
   }

   public void openScreen(ServerPlayer player) {
      Optional<TaovSafeSpotData> data = TaovIslandUtils.getSafespotAt(this.m_58899_(), this.level());
      if (data.isPresent()) {
         TaovNetworks.openSafeHarborTo(player, this.m_58899_(), data.get(), this.missions);
      }
   }

   public void acceptMission(ServerPlayer player, int index) {
      if (index >= 0 && index < this.missions.size()) {
         TaovMissionUnit mission = this.missions.get(index);
         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovMissionStorage missionStorage = TaovMissionStorage.get(this.level());
         TaovMissionData missionData = missionStorage.getOrCreate(playerKey);
         if (missionData.missions.size() < (Integer)Config.MAX_MISSION_COUNT.get()) {
            missionData.missions.add(mission);

            for (AbstractMissionTask task : mission.tasks) {
               task.onClaim(this.level(), player);
            }

            for (AbstractMissionReward reward : mission.rewards) {
               reward.onClaim(this.level(), player);
            }

            missionStorage.m_77762_();
            this.missions.remove(index);
            this.m_6596_();
            this.openScreen(player);
         }
      }
   }
}
