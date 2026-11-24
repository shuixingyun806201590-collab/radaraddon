package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.FactionProperties;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class FactionPropertyDropBattleConsequence extends AbstractBattleConsequence {
   public double scale = 1.0;

   public FactionPropertyDropBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:faction_property_drop_consequence";
   }

   public static FactionPropertyDropBattleConsequence of(double scale) {
      FactionPropertyDropBattleConsequence c = new FactionPropertyDropBattleConsequence();
      c.scale = scale;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.faction_property_drop", new Object[]{String.format("%.2f", this.scale)}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      FactionPreference preference = faction.factionPreference;
      FactionProperties factionProperties = faction.factionProperties;
      if (factionProperties.techLevel > 2.0) {
         factionProperties.techLevel = factionProperties.techLevel - (Math.random() * battleProgress + 0.25) * this.scale / preference.techModifier();
      }

      if (factionProperties.economyLevel > 2.0) {
         factionProperties.economyLevel = factionProperties.economyLevel
            - (Math.random() * battleProgress + 0.25) * this.scale / preference.salesPriceModifier();
      }

      if (factionProperties.militaryLevel > 2.0) {
         factionProperties.militaryLevel = factionProperties.militaryLevel
            - (Math.random() * battleProgress + 0.25) * this.scale / preference.militaryModifier();
      }

      if (factionProperties.industryLevel > 2.0) {
         factionProperties.industryLevel = factionProperties.industryLevel
            - (Math.random() * battleProgress + 0.25) * this.scale / preference.productionModifier();
      }

      if (factionProperties.agriculturalLevel > 2.0) {
         factionProperties.agriculturalLevel = factionProperties.agriculturalLevel
            - (Math.random() * battleProgress + 0.25) * this.scale / preference.agricultureModifier();
      }

      TaovFactionStorage.get(level).m_77762_();
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("scale", this.scale);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.scale = tag.m_128459_("scale");
   }
}
