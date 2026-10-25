package com.verr1.taov.experimental_island.events;

import com.verr1.taov.experimental_island.domain.IslandId;

public sealed interface IslandEvent permits BuildingUpgradedEvent, IslandStatusChangedEvent, IslandTierChangedEvent {
   IslandId islandId();

   long gameTime();
}
