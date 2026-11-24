package com.verr1.taov.experimental_island.domain.runtime;

public final class AirportRuntimeState implements BuildingRuntimeState {
   private double fighterCapacity;
   private double attackerCapacity;
   private double bomberCapacity;
   private double fighters;
   private double attackers;
   private double bombers;

   public AirportRuntimeState(int level) {
      this.syncCapacityFromLevel(level);
   }

   @Override
   public String typeId() {
      return "airport";
   }

   public void syncCapacityFromLevel(int level) {
      int safeLevel = Math.max(0, level);
      this.fighterCapacity = (double)safeLevel * 3.0 + 2.0;
      this.attackerCapacity = (double)safeLevel * 2.0 + 2.0;
      this.bomberCapacity = (double)safeLevel + 2.0;
      this.fighters = Math.min(this.fighters, this.fighterCapacity);
      this.attackers = Math.min(this.attackers, this.attackerCapacity);
      this.bombers = Math.min(this.bombers, this.bomberCapacity);
   }

   public double fighterCapacity() {
      return this.fighterCapacity;
   }

   public double attackerCapacity() {
      return this.attackerCapacity;
   }

   public double bomberCapacity() {
      return this.bomberCapacity;
   }

   public double fighters() {
      return this.fighters;
   }

   public double attackers() {
      return this.attackers;
   }

   public double bombers() {
      return this.bombers;
   }

   public void addFighters(double amount) {
      this.fighters = Math.min(this.fighterCapacity, this.fighters + Math.max(0.0, amount));
   }

   public void addAttackers(double amount) {
      this.attackers = Math.min(this.attackerCapacity, this.attackers + Math.max(0.0, amount));
   }

   public void addBombers(double amount) {
      this.bombers = Math.min(this.bomberCapacity, this.bombers + Math.max(0.0, amount));
   }
}
