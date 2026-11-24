package com.verr1.taov.experimental_island.domain.runtime;

public final class ShipyardRuntimeState implements BuildingRuntimeState {
   private String queuedShipTemplateId = "";
   private double completion;
   private boolean playerOrder;

   @Override
   public String typeId() {
      return "shipyard";
   }

   public String queuedShipTemplateId() {
      return this.queuedShipTemplateId;
   }

   public void queueShip(String queuedShipTemplateId, boolean playerOrder) {
      this.queuedShipTemplateId = queuedShipTemplateId == null ? "" : queuedShipTemplateId;
      this.playerOrder = playerOrder;
      this.completion = 0.0;
   }

   public boolean isIdle() {
      return this.queuedShipTemplateId.isBlank();
   }

   public double completion() {
      return this.completion;
   }

   public void setCompletion(double completion) {
      this.completion = Math.max(0.0, completion);
   }

   public boolean playerOrder() {
      return this.playerOrder;
   }

   public void clearQueue() {
      this.queuedShipTemplateId = "";
      this.completion = 0.0;
      this.playerOrder = false;
   }
}
