package com.verr1.taov.experimental_island.gameplay;

import java.util.List;
import java.util.Optional;

public interface ShipCatalog {
   Optional<ShipTemplate> find(String var1);

   List<ShipTemplate> forArchetype(String var1);

   Optional<ShipTemplate> pickForConstruction(String var1, int var2, int var3);
}
