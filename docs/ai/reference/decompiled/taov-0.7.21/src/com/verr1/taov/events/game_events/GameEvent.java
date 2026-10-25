package com.verr1.taov.events.game_events;

public abstract class GameEvent {
   private boolean canceled = false;

   public boolean isCanceled() {
      return this.canceled;
   }

   public void setCanceled(boolean canceled) {
      this.canceled = canceled;
   }
}
