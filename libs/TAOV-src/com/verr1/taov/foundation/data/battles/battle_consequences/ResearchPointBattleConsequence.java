package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class ResearchPointBattleConsequence extends AbstractBattleConsequence {
   public int researchPoint;

   public ResearchPointBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:research_point_consequence";
   }

   public static ResearchPointBattleConsequence of(int researchPoint) {
      ResearchPointBattleConsequence c = new ResearchPointBattleConsequence();
      c.researchPoint = researchPoint;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.research_point", new Object[]{this.researchPoint}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      int payout = (int)((double)this.researchPoint * teamPercentage * battleProgress);
      if (payout > 0) {
         Optional<TaovFactionData> allyOpt = TaovIslandUtils.getPlayerAlly(teamKey, level);
         if (allyOpt.isPresent()) {
            payout = (int)(allyOpt.get().factionPreference.techModifier() * (double)payout);
         }

         TaovTeamTechTreeData teamTech = TaovTeamTechStorage.get(level).getOrCreate(teamKey);
         teamTech.research_points += payout;
         faction.factionProperties.techLevel -= teamPercentage * battleProgress;
         TaovFactionStorage.get(level).m_77762_();
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("researchPoint", this.researchPoint);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.researchPoint = tag.m_128451_("researchPoint");
   }
}
