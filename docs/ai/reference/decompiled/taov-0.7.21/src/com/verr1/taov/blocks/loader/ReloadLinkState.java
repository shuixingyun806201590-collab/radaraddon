package com.verr1.taov.blocks.loader;

import java.util.ArrayList;
import java.util.List;

public enum ReloadLinkState {
   NONE(false, false, "cleared"),
   SOURCE(true, false, "source"),
   DESTINATION(false, true, "destination"),
   BOTH(true, true, "source and destination");

   private final boolean source;
   private final boolean destination;
   private final String displayName;

   private ReloadLinkState(boolean source, boolean destination, String displayName) {
      this.source = source;
      this.destination = destination;
      this.displayName = displayName;
   }

   public boolean hasSource() {
      return this.source;
   }

   public boolean hasDestination() {
      return this.destination;
   }

   public String displayName() {
      return this.displayName;
   }

   public ReloadLinkState next(boolean allowSource, boolean allowDestination) {
      List<ReloadLinkState> states = availableStates(allowSource, allowDestination);
      int currentIndex = states.indexOf(this);
      return currentIndex < 0 ? states.get(0) : states.get((currentIndex + 1) % states.size());
   }

   public static ReloadLinkState of(boolean source, boolean destination) {
      if (source && destination) {
         return BOTH;
      } else if (source) {
         return SOURCE;
      } else {
         return destination ? DESTINATION : NONE;
      }
   }

   private static List<ReloadLinkState> availableStates(boolean allowSource, boolean allowDestination) {
      List<ReloadLinkState> states = new ArrayList<>();
      states.add(NONE);
      if (allowSource) {
         states.add(SOURCE);
      }

      if (allowDestination) {
         states.add(DESTINATION);
      }

      if (allowSource && allowDestination) {
         states.add(BOTH);
      }

      return states;
   }
}
