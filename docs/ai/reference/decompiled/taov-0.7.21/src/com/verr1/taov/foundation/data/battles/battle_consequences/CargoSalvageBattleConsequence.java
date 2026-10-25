package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.IslandCargo;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class CargoSalvageBattleConsequence extends AbstractBattleConsequence {
   public double scale = 1.0;
   public long islandKey;

   public CargoSalvageBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:cargo_salvage_consequence";
   }

   public static CargoSalvageBattleConsequence of(double scale, long islandKey) {
      CargoSalvageBattleConsequence c = new CargoSalvageBattleConsequence();
      c.scale = scale;
      c.islandKey = islandKey;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.cargo_salvage", new Object[]{String.format("%.1f", this.scale * 75.0)}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(this.islandKey);
      if (island != null) {
         IslandCargo cargo = island.cargo;
         double contribution = teamPercentage * battleProgress;
         cargo.mechanical_parts = cargo.mechanical_parts - (Math.random() * 0.5 + 0.5) * this.scale * contribution * cargo.mechanical_parts;
         cargo.ship_steel = cargo.ship_steel - (Math.random() * 0.5 + 0.5) * this.scale * contribution * cargo.ship_steel;
         cargo.buildingMaterial = cargo.buildingMaterial - (Math.random() * 0.5 + 0.5) * this.scale * contribution * cargo.buildingMaterial;
         cargo.luxury = cargo.luxury - (Math.random() * 0.5 + 0.5) * this.scale * contribution * cargo.luxury;
         islandStorage.m_77762_();
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("scale", this.scale);
      tag.m_128356_("islandKey", this.islandKey);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.scale = tag.m_128459_("scale");
      this.islandKey = tag.m_128454_("islandKey");
   }
}
