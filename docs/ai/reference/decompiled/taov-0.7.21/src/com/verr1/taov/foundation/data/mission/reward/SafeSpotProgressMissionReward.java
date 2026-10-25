package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonObject;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.util.JsonUtils;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class SafeSpotProgressMissionReward extends AbstractMissionReward implements JsonConfigurable {
   public double progress;
   public BlockPos safeSpot = BlockPos.f_121853_;
   public int safeSpotLevel = 1;

   public static SafeSpotProgressMissionReward of(double progress, BlockPos safeSpot) {
      SafeSpotProgressMissionReward task = new SafeSpotProgressMissionReward();
      task.safeSpot = safeSpot;
      task.progress = progress;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:safespot_progress_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      Optional<TaovSafeSpotData> safeSpotOpt = TaovIslandUtils.getSafespotAt(this.safeSpot, level);
      if (safeSpotOpt.isPresent()) {
         TaovSafeSpotData actualSafeSpot = safeSpotOpt.get();
         if (actualSafeSpot.upgradeProgress < 1.0) {
            Optional<TaovFactionData> allyOpt = TaovIslandUtils.getTeamAlliedFaction(team, level);
            if (allyOpt.isPresent()) {
               this.progress = this.progress * allyOpt.get().factionPreference.developmentModifier();
            }

            actualSafeSpot.upgradeProgress = actualSafeSpot.upgradeProgress + this.progress / (double)actualSafeSpot.harborLevel;
            if (actualSafeSpot.upgradeProgress > 1.0) {
               actualSafeSpot.harborLevel = Math.min(actualSafeSpot.harborLevel + 1, 5);
               actualSafeSpot.upgradeProgress = 0.0;
               TaovAdvancements.UPGRADE_SAFESPOT.award(level, team);
            }

            TaovSafeSpotStorage.get(level).m_77762_();
         }
      }
   }

   @Override
   public void initProcess(ServerLevel level, BlockPos pos, int missionLevel) {
      Optional<TaovSafeSpotData> safeSpotOpt = TaovIslandUtils.getSafespotAt(pos, level);
      if (safeSpotOpt.isPresent()) {
         this.safeSpot = safeSpotOpt.get().pos;
         this.safeSpotLevel = safeSpotOpt.get().harborLevel;
      } else {
         this.safeSpot = pos;
      }
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      text.add(
         Component.m_237110_(
            "screen.taov_core.mission.safespot_progress_reward",
            new Object[]{this.safeSpot.m_123341_(), this.safeSpot.m_123343_(), String.format("%.1f", this.progress * 100.0 / (double)this.safeSpotLevel)}
         )
      );
      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("progress", this.progress);
      tag.m_128365_("SafeSpot", SerializeUtils.BLOCK_POS.serialize(this.safeSpot));
      tag.m_128405_("SafeSpotLevel", this.safeSpotLevel);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.progress = tag.m_128459_("progress");
      this.safeSpot = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("SafeSpot"));
      this.safeSpotLevel = tag.m_128451_("SafeSpotLevel");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.progress = JsonUtils.getDouble(params, "progress", 0.2);
   }
}
