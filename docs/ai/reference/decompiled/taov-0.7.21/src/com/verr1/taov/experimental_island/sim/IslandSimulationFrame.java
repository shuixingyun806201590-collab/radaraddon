package com.verr1.taov.experimental_island.sim;

import com.verr1.taov.experimental_island.domain.IslandLifecycleStatus;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.events.IslandEvent;
import java.util.ArrayList;
import java.util.List;

public final class IslandSimulationFrame {
   private final IslandState island;
   private final int initialUsableTreasury;
   private final int buildingCount;
   private final int initialIslandTier;
   private final IslandLifecycleStatus initialStatus;
   private final List<IslandEvent> pendingEvents;
   private double workingProductivity;
   private double nextProductivity;
   private double deltaTreasury;
   private double deltaDevelopment;
   private double deltaTierProgress;
   private double deltaFood;
   private double deltaFriendliness;
   private double foodGap;
   private double luxuryBoost;
   private double vaultConsumptionChance;
   private double declareWarChance;

   public IslandSimulationFrame(IslandState island, IslandSimulationContext context) {
      this.island = island;
      this.initialUsableTreasury = (int)(island.treasury() - (double)context.balance().neutralTreasury(island.islandTier()));
      this.buildingCount = Math.max(1, island.buildingCount());
      this.initialIslandTier = island.islandTier();
      this.initialStatus = island.status();
      this.pendingEvents = new ArrayList<>();
      this.workingProductivity = island.productivity();
      this.nextProductivity = 0.0;
   }

   public IslandState island() {
      return this.island;
   }

   public int initialUsableTreasury() {
      return this.initialUsableTreasury;
   }

   public int buildingCount() {
      return this.buildingCount;
   }

   public int initialIslandTier() {
      return this.initialIslandTier;
   }

   public IslandLifecycleStatus initialStatus() {
      return this.initialStatus;
   }

   public double workingProductivity() {
      return this.workingProductivity;
   }

   public void setWorkingProductivity(double workingProductivity) {
      this.workingProductivity = Math.max(0.0, workingProductivity);
   }

   public double nextProductivity() {
      return this.nextProductivity;
   }

   public void setNextProductivity(double nextProductivity) {
      this.nextProductivity = Math.max(0.0, nextProductivity);
   }

   public void addNextProductivity(double delta) {
      this.nextProductivity = Math.max(0.0, this.nextProductivity + delta);
   }

   public double deltaTreasury() {
      return this.deltaTreasury;
   }

   public void addTreasury(double delta) {
      this.deltaTreasury += delta;
   }

   public double deltaDevelopment() {
      return this.deltaDevelopment;
   }

   public void addDevelopment(double delta) {
      this.deltaDevelopment += delta;
   }

   public double deltaTierProgress() {
      return this.deltaTierProgress;
   }

   public void addTierProgress(double delta) {
      this.deltaTierProgress += delta;
   }

   public double deltaFood() {
      return this.deltaFood;
   }

   public void addFood(double delta) {
      this.deltaFood += delta;
   }

   public double deltaFriendliness() {
      return this.deltaFriendliness;
   }

   public void addFriendliness(double delta) {
      this.deltaFriendliness += delta;
   }

   public double foodGap() {
      return this.foodGap;
   }

   public void setFoodGap(double foodGap) {
      this.foodGap = foodGap;
   }

   public double luxuryBoost() {
      return this.luxuryBoost;
   }

   public void setLuxuryBoost(double luxuryBoost) {
      this.luxuryBoost = luxuryBoost;
   }

   public double vaultConsumptionChance() {
      return this.vaultConsumptionChance;
   }

   public void setVaultConsumptionChance(double vaultConsumptionChance) {
      this.vaultConsumptionChance = Math.max(0.0, vaultConsumptionChance);
   }

   public double declareWarChance() {
      return this.declareWarChance;
   }

   public void addDeclareWarChance(double declareWarChance) {
      this.declareWarChance += declareWarChance;
   }

   public void emit(IslandEvent event) {
      this.pendingEvents.add(event);
   }

   public List<IslandEvent> drainEvents() {
      List<IslandEvent> drained = List.copyOf(this.pendingEvents);
      this.pendingEvents.clear();
      return drained;
   }
}
