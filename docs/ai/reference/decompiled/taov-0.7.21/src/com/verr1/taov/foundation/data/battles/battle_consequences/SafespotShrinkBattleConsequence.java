package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class SafespotShrinkBattleConsequence extends AbstractBattleConsequence {
   public long safeSpot;
   public double shrink;

   public SafespotShrinkBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:safespot_shrink_consequence";
   }

   public static SafespotShrinkBattleConsequence of(long safespot, double shrink) {
      SafespotShrinkBattleConsequence c = new SafespotShrinkBattleConsequence();
      c.safeSpot = safespot;
      c.shrink = shrink;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      BlockPos pos = BlockPos.m_122022_(this.safeSpot);
      description.add(
         Component.m_237110_("screen.taov_core.consequence.safespot_shrink", new Object[]{pos.m_123341_(), pos.m_123343_(), String.format("%.0f", this.shrink)})
      );
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      double shrink = battleProgress * this.shrink;
      TaovSafeSpotStorage storage = TaovSafeSpotStorage.get(level);
      TaovSafeSpotData safeSpotData = storage.get(BlockPos.m_122022_(this.safeSpot));
      if (safeSpotData != null) {
         safeSpotData.range -= (int)shrink;
         safeSpotData.range = Math.max(210, safeSpotData.range);
         storage.m_77762_();
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("safespot", this.safeSpot);
      tag.m_128347_("shrink", this.shrink);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.safeSpot = tag.m_128454_("safespot");
      this.shrink = tag.m_128459_("shrink");
   }
}
