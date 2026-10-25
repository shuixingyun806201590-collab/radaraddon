package com.verr1.taov.experimental_island.world;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;

public final class BlueprintLayout {
   private final String blueprintId;
   private final Map<BlockPos, BlueprintCell> cells;

   public BlueprintLayout(String blueprintId, Map<BlockPos, BlueprintCell> cells) {
      if (blueprintId != null && !blueprintId.isBlank()) {
         this.blueprintId = blueprintId;
         Map<BlockPos, BlueprintCell> copied = new LinkedHashMap<>();
         if (cells != null) {
            for (Entry<BlockPos, BlueprintCell> entry : cells.entrySet()) {
               copied.put(Objects.requireNonNull(entry.getKey()), Objects.requireNonNull(entry.getValue()));
            }
         }

         this.cells = copied;
      } else {
         throw new IllegalArgumentException("blueprintId must not be blank");
      }
   }

   public String blueprintId() {
      return this.blueprintId;
   }

   public Map<BlockPos, BlueprintCell> cells() {
      return Collections.unmodifiableMap(this.cells);
   }

   public boolean isEmpty() {
      return this.cells.isEmpty();
   }
}
