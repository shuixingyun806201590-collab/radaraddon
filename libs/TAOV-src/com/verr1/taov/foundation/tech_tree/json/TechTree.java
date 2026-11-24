package com.verr1.taov.foundation.tech_tree.json;

import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.foundation.tech_tree.TechCoordinate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class TechTree {
   private final String id;
   private final List<AbstractTechUnit> units;
   private final Map<Long, AbstractTechUnit> byCoord;

   TechTree(String id, List<AbstractTechUnit> units) {
      this.id = id;
      List<AbstractTechUnit> copy = Collections.unmodifiableList(new ArrayList<>(units));
      this.units = copy;
      Map<Long, AbstractTechUnit> map = new HashMap<>();

      for (AbstractTechUnit u : copy) {
         if (u.coordinate != null) {
            Long key = u.coordinate.toLong();
            if (map.containsKey(key)) {
               throw new IllegalArgumentException("Duplicate coord " + u.coordinate + " in tech tree \"" + id + "\"");
            }

            map.put(key, u);
         }
      }

      this.byCoord = Collections.unmodifiableMap(map);
   }

   public String id() {
      return this.id;
   }

   public List<AbstractTechUnit> units() {
      return this.units;
   }

   public Optional<AbstractTechUnit> get(TechCoordinate coord) {
      return Optional.ofNullable(this.byCoord.get(coord.toLong()));
   }

   public Map<Long, AbstractTechUnit> getMapAll() {
      return this.byCoord;
   }

   public boolean contains(TechCoordinate coord) {
      return this.byCoord.containsKey(coord.toLong());
   }
}
