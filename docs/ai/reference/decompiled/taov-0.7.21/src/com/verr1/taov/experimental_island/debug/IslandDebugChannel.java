package com.verr1.taov.experimental_island.debug;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;

public enum IslandDebugChannel {
   RUNTIME,
   SIMULATION,
   CONSTRUCTION,
   PROJECTION,
   REPAIR,
   BINDING,
   FOOTPRINT,
   DIRTY,
   RESOURCE;

   public String id() {
      return this.name().toLowerCase(Locale.ROOT);
   }

   @Nullable
   public static IslandDebugChannel parse(@Nullable String raw) {
      if (raw != null && !raw.isBlank()) {
         String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');

         for (IslandDebugChannel channel : values()) {
            if (channel.name().equals(normalized)) {
               return channel;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   public static String joinedIds() {
      return Arrays.stream(values()).map(IslandDebugChannel::id).collect(Collectors.joining(", "));
   }
}
