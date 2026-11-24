package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonObject;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class SafeSpotUpgradeMissionReward extends AbstractMissionReward implements JsonConfigurable {
   public int toLevel;
   public BlockPos safeSpot = BlockPos.f_121853_;

   public static SafeSpotUpgradeMissionReward of(int toLevel, BlockPos safeSpot) {
      SafeSpotUpgradeMissionReward task = new SafeSpotUpgradeMissionReward();
      task.safeSpot = safeSpot;
      task.toLevel = toLevel;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:safespot_upgrade_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      Optional<TaovSafeSpotData> safeSpotOpt = TaovIslandUtils.getSafespotAt(this.safeSpot, level);
      if (safeSpotOpt.isPresent()) {
         TaovSafeSpotData actualSafeSpot = safeSpotOpt.get();
         if (this.toLevel > actualSafeSpot.harborLevel) {
            actualSafeSpot.harborLevel = this.toLevel;
            actualSafeSpot.upgradeProgress = 0.0;
            TaovAdvancements.UPGRADE_SAFESPOT.award(level, team);
            TaovSafeSpotStorage.get(level).m_77762_();
         }
      }
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      text.add(
         Component.m_237110_(
            "screen.taov_core.mission.safespot_upgrade_reward", new Object[]{this.safeSpot.m_123341_(), this.safeSpot.m_123343_(), this.toLevel}
         )
      );
      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("toLevel", this.toLevel);
      tag.m_128365_("SafeSpot", SerializeUtils.BLOCK_POS.serialize(this.safeSpot));
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.toLevel = tag.m_128451_("toLevel");
      this.safeSpot = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("SafeSpot"));
   }

   @Override
   public void loadFromJson(JsonObject params) {
   }
}
