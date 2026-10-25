package com.verr1.taov.experimental_island.domain.runtime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class HarborRuntimeState implements BuildingRuntimeState {
   private int capacity;
   private final List<String> shipTemplateIds = new ArrayList<>();

   public HarborRuntimeState(int capacity) {
      this.capacity = Math.max(0, capacity);
   }

   @Override
   public String typeId() {
      return "harbor";
   }

   public int capacity() {
      return this.capacity;
   }

   public void setCapacity(int capacity) {
      this.capacity = Math.max(0, capacity);
   }

   public List<String> shipTemplateIds() {
      return Collections.unmodifiableList(this.shipTemplateIds);
   }

   public boolean hasRoom() {
      return this.shipTemplateIds.size() < this.capacity;
   }

   public boolean addShip(String shipTemplateId) {
      if (!this.hasRoom()) {
         return false;
      } else {
         this.shipTemplateIds.add(shipTemplateId);
         return true;
      }
   }

   public boolean removeShip(String shipTemplateId) {
      return this.shipTemplateIds.remove(shipTemplateId);
   }
}
