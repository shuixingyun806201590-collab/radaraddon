package com.verr1.taov.foundation.data.mission.json;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

public final class RewardEntries {
   private static Map<ResourceLocation, RewardEntry> ALL = new HashMap<>();

   private RewardEntries() {
   }

   public static void setAll(Map<ResourceLocation, RewardEntry> map) {
      ALL = new HashMap<>(map);
   }

   public static Optional<RewardEntry> get(ResourceLocation id) {
      return Optional.ofNullable(ALL.get(id));
   }

   public static Collection<RewardEntry> all() {
      return Collections.unmodifiableCollection(ALL.values());
   }
}
