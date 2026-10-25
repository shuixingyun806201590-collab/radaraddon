package com.verr1.taov.events.game_events;

import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireProjectile;

public class HellFireLockEvent extends GameEvent {
   public final long destination;
   public final HellFireProjectile source;

   public HellFireLockEvent(long destination, HellFireProjectile source) {
      this.destination = destination;
      this.source = source;
   }
}
