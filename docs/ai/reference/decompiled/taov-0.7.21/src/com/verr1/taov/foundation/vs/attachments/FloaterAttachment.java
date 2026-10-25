package com.verr1.taov.foundation.vs.attachments;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.verr1.taov.Config;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

public class FloaterAttachment implements ShipForcesInducer {
   private int floaterCount = 0;
   @JsonIgnore
   private int lastFloaterCount = -1;
   @JsonIgnore
   public transient ServerShip ship;

   public int getFloaterCount() {
      return this.floaterCount;
   }

   public void setFloaterCount(int floaterCount) {
      this.floaterCount = floaterCount;
   }

   public static FloaterAttachment getOrCreate(ServerShip ship) {
      FloaterAttachment obj = (FloaterAttachment)ship.getAttachment(FloaterAttachment.class);
      if (obj == null) {
         obj = new FloaterAttachment();
         obj.ship = ship;
         ship.saveAttachment(FloaterAttachment.class, obj);
      } else {
         obj.ship = ship;
      }

      return obj;
   }

   public void addFloater() {
      this.floaterCount++;
      if (this.ship != null) {
         this.ship.saveAttachment(FloaterAttachment.class, this);
      }
   }

   public void removeFloater() {
      this.floaterCount--;
      if (this.floaterCount < 0) {
         this.floaterCount = 0;
      }

      if (this.ship != null) {
         this.ship.saveAttachment(FloaterAttachment.class, this);
      }
   }

   public void setFloater(int floater) {
      this.floaterCount = floater;
      if (this.ship != null) {
         this.ship.saveAttachment(FloaterAttachment.class, this);
      }
   }

   public void refresh() {
      if (this.ship != null) {
         this.ship.saveAttachment(FloaterAttachment.class, this);
      }
   }

   public void applyForces(@NotNull PhysShip physShip) {
      if (this.floaterCount != this.lastFloaterCount && this.ship != null) {
         double buoyancy = calculateBuoyantFactor(this.ship.getInertiaData().getMass(), (double)this.floaterCount);
         physShip.setBuoyantFactor(buoyancy);
         this.lastFloaterCount = this.floaterCount;
      }
   }

   public static double calculateBuoyantFactor(double mass, double floaterCount) {
      mass /= 1000.0;
      return floaterCount < mass / 19.0
         ? 1.0
         : (Double)Config.FLOATER_CONSTANT.get() + (Double)Config.FLOATER_COEFFICIENT.get() * Math.max(0.0, floaterCount - mass / 50.0) / mass;
   }

   private void deleteIfEmpty() {
      if (this.floaterCount <= 0 && this.ship != null) {
         this.ship.saveAttachment(FloaterAttachment.class, null);
      }
   }
}
