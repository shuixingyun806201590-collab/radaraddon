package com.verr1.taov.foundation.vs.attachments;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalManager;
import kotlin.jvm.functions.Function1;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;

public class AIManagerForceInducer extends ExpirableForceInducer<LogicalManager> {
   @JsonIgnore
   private double explosionResistanceNerf = 1.0;
   @JsonIgnore
   private double armorResistanceMultiplier = 1.0;

   public static AIManagerForceInducer getOrCreate(ServerShip ship) {
      AIManagerForceInducer obj = (AIManagerForceInducer)ship.getAttachment(AIManagerForceInducer.class);
      if (obj == null) {
         obj = new AIManagerForceInducer();
         ship.saveAttachment(AIManagerForceInducer.class, obj);
      }

      return obj;
   }

   public double explosionResistanceNerf() {
      return this.explosionResistanceNerf;
   }

   public void setExplosionResistanceNerf(double explosionResistanceNerf) {
      this.explosionResistanceNerf = explosionResistanceNerf;
   }

   public double armorResistanceMultiplier() {
      return this.armorResistanceMultiplier;
   }

   public void setArmorResistanceMultiplier(double armorResistanceMultiplier) {
      this.armorResistanceMultiplier = armorResistanceMultiplier;
   }

   protected void consume(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookUp, @NotNull LogicalManager logicalManager) {
      physShip.setBuoyantFactor(logicalManager.controlContext().currentBuoyancyFactor);
   }
}
