package com.verr1.taov.events.game_events;

public class HellFireScanEvent extends GameEvent {
   public final long scannedShipId;

   public HellFireScanEvent(long scannedShipId) {
      this.scannedShipId = scannedShipId;
   }
}
