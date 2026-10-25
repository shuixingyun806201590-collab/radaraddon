package com.verr1.taov.experimental_island.sim.processors;

import com.verr1.taov.experimental_island.domain.IslandLifecycleStatus;
import com.verr1.taov.experimental_island.events.IslandStatusChangedEvent;
import com.verr1.taov.experimental_island.events.IslandTierChangedEvent;
import com.verr1.taov.experimental_island.gameplay.IslandSimulationMath;
import com.verr1.taov.experimental_island.sim.IslandProcessor;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class SettlementProcessor implements IslandProcessor {
   @Override
   public String id() {
      return "settlement";
   }

   @Override
   public void process(IslandSimulationFrame frame, IslandSimulationContext context) {
      frame.island().setTreasury(frame.island().treasury() + frame.deltaTreasury());
      frame.island().setTierProgress(frame.island().tierProgress() + frame.deltaTierProgress());
      frame.island().setDevelopment(frame.island().development() + frame.deltaDevelopment());
      frame.island().setFood(frame.island().food() + frame.deltaFood());
      frame.island().setFriendliness(frame.island().friendliness() + frame.deltaFriendliness());
      frame.island().setProductivity(frame.nextProductivity());
      if (frame.island().tierProgress() > 1.0 && frame.island().islandTier() < frame.island().maxIslandTier()) {
         int currentTier = frame.island().islandTier();
         frame.island().setTierProgress(0.0);
         frame.island().setDevelopment(frame.island().development() * (double)currentTier / (double)(currentTier + 1));
         frame.island().setIslandTier(currentTier + 1);
      }

      if (frame.island().status() == IslandLifecycleStatus.CONFLICT) {
         frame.island().setFriendliness(0.0);
      } else if (frame.island().status() == IslandLifecycleStatus.RECOVERING) {
         frame.island().setFriendliness(0.5);
      }

      if (frame.island().statusTicksRemaining() > 0) {
         frame.island().setStatusTicksRemaining(frame.island().statusTicksRemaining() - 1);
         if (frame.island().statusTicksRemaining() <= 0) {
            if (frame.island().status() == IslandLifecycleStatus.CONFLICT) {
               frame.island().setStatus(IslandLifecycleStatus.RECOVERING);
               frame.island().setStatusTicksRemaining(12);
            } else if (frame.island().status() == IslandLifecycleStatus.RECOVERING) {
               frame.island().setStatus(IslandLifecycleStatus.NORMAL);
            }
         }
      }

      IslandSimulationMath.clampEconomy(frame.island(), context.balance());
      if (frame.island().islandTier() != frame.initialIslandTier()) {
         frame.emit(new IslandTierChangedEvent(frame.island().id(), context.gameTime(), frame.initialIslandTier(), frame.island().islandTier()));
      }

      if (frame.island().status() != frame.initialStatus()) {
         frame.emit(new IslandStatusChangedEvent(frame.island().id(), context.gameTime(), frame.initialStatus(), frame.island().status()));
      }
   }
}
