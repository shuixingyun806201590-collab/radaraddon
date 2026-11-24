package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.util.TaovMathUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class WorldPropertiesBattleConsequence extends AbstractBattleConsequence {
   public double deltaTension = 0.0;
   public double deltaTrade = 0.0;
   public double deltaAbundance = 0.0;

   public WorldPropertiesBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:world_properties_consequence";
   }

   public static WorldPropertiesBattleConsequence of(double deltaTension, double deltaTrade, double deltaAbundance) {
      WorldPropertiesBattleConsequence c = new WorldPropertiesBattleConsequence();
      c.deltaTension = deltaTension;
      c.deltaTrade = deltaTrade;
      c.deltaAbundance = deltaAbundance;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.world.tension", new Object[]{String.format("%+.2f", this.deltaTension)}));
      description.add(Component.m_237110_("screen.taov_core.consequence.world.trade", new Object[]{String.format("%+.2f", this.deltaTrade)}));
      description.add(Component.m_237110_("screen.taov_core.consequence.world.abundance", new Object[]{String.format("%+.2f", this.deltaAbundance)}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      double percent = teamPercentage * battleProgress;
      TaovWorldStatsStorage storage = TaovWorldStatsStorage.get(level);
      TaovWorldStatsData worldData = storage.get(0L);
      WorldPeriodicalProperties properties = worldData.worldPeriodicalProperties;
      properties.worldTension = TaovMathUtils.saturateDouble(properties.worldTension + this.deltaTension * percent, 1.4, 0.6);
      properties.tradeProsperity = TaovMathUtils.saturateDouble(properties.tradeProsperity + this.deltaTrade * percent, 1.3, 0.7);
      properties.abundance = TaovMathUtils.saturateDouble(properties.abundance + this.deltaAbundance * percent, 1.4, 0.6);
      storage.m_77762_();
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("deltaTension", this.deltaTension);
      tag.m_128347_("deltaTrade", this.deltaTrade);
      tag.m_128347_("deltaAbundance", this.deltaAbundance);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.deltaTension = tag.m_128459_("deltaTension");
      this.deltaTrade = tag.m_128459_("deltaTrade");
      this.deltaAbundance = tag.m_128459_("deltaAbundance");
   }
}
