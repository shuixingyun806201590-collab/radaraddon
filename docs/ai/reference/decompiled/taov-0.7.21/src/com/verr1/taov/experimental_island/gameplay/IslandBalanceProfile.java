package com.verr1.taov.experimental_island.gameplay;

public record IslandBalanceProfile(
   double foodConsumption,
   double taxRate,
   double naturalProgressRate,
   double developmentGrowth,
   double productionRate,
   double friendlinessCoefficient,
   double wealthTaxRate,
   double arsenalUpgradeRate,
   double airportUpgradeRate,
   double harborUpgradeRate,
   double arsenalBoost,
   double factoryCoefficient,
   int buildingMaxLevel,
   double foodPerStock
) {
   public static IslandBalanceProfile standard() {
      return new IslandBalanceProfile(0.0476, 75.0, 0.0317, 0.1071, 0.333, 0.01893, 0.03, 0.0238, 0.0159, 0.0159, 0.08, 2.5, 5, 0.08);
   }

   public int neutralTreasury(int islandTier) {
      return islandTier * 500 + 200;
   }

   public int wealthTaxThreshold(int islandTier) {
      return islandTier * 800 + 1500;
   }

   public int standardCargoCap(int islandTier) {
      return islandTier * 5 + 5;
   }

   public double maximumFood(int islandTier) {
      return (double)islandTier * 2.0;
   }
}
