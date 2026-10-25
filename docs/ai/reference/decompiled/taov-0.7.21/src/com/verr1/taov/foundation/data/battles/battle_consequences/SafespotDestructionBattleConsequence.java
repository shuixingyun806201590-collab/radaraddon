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

public class SafespotDestructionBattleConsequence extends AbstractBattleConsequence {
   public long safeSpot;
   public double destruct;

   public SafespotDestructionBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:safespot_destruction_consequence";
   }

   public static SafespotDestructionBattleConsequence of(long safespot, double destruct) {
      SafespotDestructionBattleConsequence c = new SafespotDestructionBattleConsequence();
      c.safeSpot = safespot;
      c.destruct = destruct;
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
         Component.m_237110_(
            "screen.taov_core.consequence.safespot_destruct", new Object[]{pos.m_123341_(), pos.m_123343_(), String.format("%.1f", this.destruct * 100.0)}
         )
      );
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      double levelDrop = battleProgress * this.destruct;
      TaovSafeSpotStorage storage = TaovSafeSpotStorage.get(level);
      TaovSafeSpotData safeSpotData = storage.get(BlockPos.m_122022_(this.safeSpot));
      if (safeSpotData != null) {
         double oldLevel = (double)safeSpotData.harborLevel + safeSpotData.upgradeProgress;
         double newLevel = oldLevel - levelDrop;
         newLevel = Math.max(1.0, newLevel);
         safeSpotData.harborLevel = (int)Math.floor(newLevel);
         safeSpotData.upgradeProgress = newLevel - Math.floor(newLevel);
         storage.m_77762_();
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("safespot", this.safeSpot);
      tag.m_128347_("destruct", this.destruct);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.safeSpot = tag.m_128454_("safespot");
      this.destruct = tag.m_128459_("destruct");
   }
}
