package com.verr1.taov.experimental_island.domain.runtime;

public final class EmptyRuntimeState implements BuildingRuntimeState {
   public static final EmptyRuntimeState INSTANCE = new EmptyRuntimeState();

   private EmptyRuntimeState() {
   }

   @Override
   public String typeId() {
      return "empty";
   }
}
