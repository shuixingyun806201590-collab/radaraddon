package com.verr1.taov.experimental_island.sim.processors;

import com.verr1.taov.experimental_island.domain.IslandLifecycleStatus;
import com.verr1.taov.experimental_island.sim.IslandProcessor;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;
import java.util.concurrent.ThreadLocalRandom;

public final class MilitaryProcessor implements IslandProcessor {
   @Override
   public String id() {
      return "military";
   }

   @Override
   public void process(IslandSimulationFrame frame, IslandSimulationContext context) {
      int islandTier = frame.island().islandTier();
      int wealthTaxThreshold = context.balance().wealthTaxThreshold(islandTier);
      if (frame.island().treasury() > (double)wealthTaxThreshold) {
         frame.addTreasury((double)(-((int)(context.balance().wealthTaxRate() * (frame.island().treasury() - (double)wealthTaxThreshold)))));
      }

      if (frame.island().status() == IslandLifecycleStatus.NORMAL
         && frame.island().friendliness() < 0.5
         && ThreadLocalRandom.current().nextDouble() < frame.declareWarChance()) {
         frame.island().setStatus(IslandLifecycleStatus.CONFLICT);
         frame.island().setStatusTicksRemaining(islandTier * 4 + 8);
      }
   }
}
