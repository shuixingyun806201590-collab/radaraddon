package com.verr1.taov.experimental_island.domain.runtime;

import com.verr1.taov.experimental_island.gameplay.IslandIndustryKind;
import java.util.Objects;

public final class FactoryRuntimeState implements BuildingRuntimeState {
   private IslandIndustryKind industryKind;

   public FactoryRuntimeState(IslandIndustryKind industryKind) {
      this.industryKind = Objects.requireNonNull(industryKind);
   }

   @Override
   public String typeId() {
      return "factory";
   }

   public IslandIndustryKind industryKind() {
      return this.industryKind;
   }

   public void setIndustryKind(IslandIndustryKind industryKind) {
      this.industryKind = Objects.requireNonNull(industryKind);
   }
}
