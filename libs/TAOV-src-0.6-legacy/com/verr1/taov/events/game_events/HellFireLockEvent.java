package com.verr1.taov.events.game_events;

public class HellFireLockEvent extends GameEvent {
   public final long lockedShipId;

   public HellFireLockEvent(long lockedShipId) {
      this.lockedShipId = lockedShipId;
   }
}
