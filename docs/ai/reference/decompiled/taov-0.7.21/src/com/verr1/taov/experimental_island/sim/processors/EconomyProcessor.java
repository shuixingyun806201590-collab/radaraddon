package com.verr1.taov.experimental_island.sim.processors;

import com.verr1.taov.experimental_island.gameplay.IslandSimulationMath;
import com.verr1.taov.experimental_island.sim.IslandProcessor;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class EconomyProcessor implements IslandProcessor {
   @Override
   public String id() {
      return "economy";
   }

   @Override
   public void process(IslandSimulationFrame frame, IslandSimulationContext context) {
      double luxuryBoost = 0.0;
      double luxury = frame.island().stockpile("luxury");
      if (luxury > 1.0) {
         luxuryBoost = 0.1;
         frame.island().addStockpile("luxury", -0.25 * context.balance().factoryCoefficient());
      }

      frame.setLuxuryBoost(luxuryBoost);
      int islandTier = frame.island().islandTier();
      double foodGap = frame.island().food() - (double)islandTier;
      frame.setFoodGap(foodGap);
      frame.addTreasury(frame.island().development() * (double)islandTier * context.balance().taxRate() * (0.5 + frame.island().attractiveness() / 2.0));
      frame.addTierProgress(
         frame.island().development()
            * context.balance().naturalProgressRate()
            * (foodGap / (double)islandTier + 0.5 + luxuryBoost)
            / Math.sqrt((double)islandTier)
      );
      frame.addDevelopment((foodGap / (double)islandTier + 0.1 + luxuryBoost) * context.balance().developmentGrowth() / (1.0 + frame.island().development()));
      frame.setNextProductivity(
         (double)islandTier * context.balance().productionRate() * frame.island().development() * (frame.island().oreResource() + luxuryBoost / 2.0)
      );
      frame.addFood(-frame.island().development() * context.balance().foodConsumption() * (double)islandTier * (1.5 - frame.island().foodResource()));
      frame.addFriendliness(
         (1.0 - frame.island().aggressiveness() - frame.island().friendliness() + luxuryBoost / 2.0) * context.balance().friendlinessCoefficient()
      );
      double vaultChance = Math.max(0.0, (double)frame.initialUsableTreasury() / Math.max(frame.island().treasury(), 1.0));
      frame.setVaultConsumptionChance(vaultChance);
      frame.addFood(frame.workingProductivity() * context.balance().foodConsumption() * (double)islandTier);
      frame.setWorkingProductivity(frame.workingProductivity() * Math.max(1.0 + Math.min(foodGap / (double)islandTier, 0.0), 0.25));
      if (foodGap < 0.0) {
         if (frame.island().treasury() > 0.0 && IslandSimulationMath.roll(Math.max(vaultChance, 0.2))) {
            frame.addTreasury((double)(-islandTier) * 15.0);
            frame.addFood(context.balance().foodConsumption() * (double)islandTier);
         }

         if (frame.island().food() < (double)islandTier / 3.0) {
            frame.addFriendliness(-0.025);
         }
      }

      if (frame.island().treasury() < 0.0) {
         frame.addFriendliness(-0.001136);
      }
   }
}
