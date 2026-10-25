package com.verr1.taov.experimental_island.sim;

import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.events.IslandEventDispatcher;
import com.verr1.taov.experimental_island.sim.processors.BuildingRuntimeProcessor;
import com.verr1.taov.experimental_island.sim.processors.DiplomacyProcessor;
import com.verr1.taov.experimental_island.sim.processors.EconomyProcessor;
import com.verr1.taov.experimental_island.sim.processors.ExpansionProcessor;
import com.verr1.taov.experimental_island.sim.processors.MilitaryProcessor;
import com.verr1.taov.experimental_island.sim.processors.RepairProcessor;
import com.verr1.taov.experimental_island.sim.processors.SettlementProcessor;
import com.verr1.taov.experimental_island.sim.processors.TradeProcessor;
import java.util.List;
import java.util.Objects;

public final class IslandSimulationService {
   private final List<IslandProcessor> processors;
   private final IslandEventDispatcher eventDispatcher;

   public IslandSimulationService(List<IslandProcessor> processors) {
      this(processors, IslandEventDispatcher.noOp());
   }

   public IslandSimulationService(List<IslandProcessor> processors, IslandEventDispatcher eventDispatcher) {
      this.processors = List.copyOf(Objects.requireNonNull(processors));
      this.eventDispatcher = Objects.requireNonNull(eventDispatcher);
   }

   public static IslandSimulationService standard() {
      return new IslandSimulationService(
         List.of(
            new EconomyProcessor(),
            new BuildingRuntimeProcessor(),
            new MilitaryProcessor(),
            new SettlementProcessor(),
            new ExpansionProcessor(),
            new TradeProcessor(),
            new RepairProcessor(),
            new DiplomacyProcessor()
         ),
         IslandEventDispatcher.standard()
      );
   }

   public List<IslandProcessor> processors() {
      return this.processors;
   }

   public void simulate(Iterable<IslandState> islands, IslandSimulationContext context) {
      for (IslandState island : islands) {
         this.simulate(island, context);
      }
   }

   public void simulate(IslandState island, IslandSimulationContext context) {
      IslandSimulationFrame frame = new IslandSimulationFrame(island, context);

      for (IslandProcessor processor : this.processors) {
         processor.process(frame, context);
      }

      this.eventDispatcher.dispatchPending(frame, context);
   }
}
