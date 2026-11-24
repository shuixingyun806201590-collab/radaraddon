package com.verr1.taov;

import com.verr1.taov.events.game_events.TaovGameEventBus;
import com.verr1.taov.foundation.debug.render.ServerDbRenderDispatcher;
import com.verr1.taov.foundation.threat_eval.ShipThreatScanService;
import com.verr1.taov.workers.NavalClearanceCacheWorker;
import com.verr1.taov.workers.ServerShipTracker;

public class TaovServer {
   public static final NavalClearanceCacheWorker CLEARANCE_WORKER = new NavalClearanceCacheWorker();
   public static final ServerDbRenderDispatcher RENDER_DISPATCHER = new ServerDbRenderDispatcher();
   public static final ServerShipTracker SHIP_TRACKER = new ServerShipTracker();
   public static final ShipThreatScanService SHIP_THREAT_SCAN_SERVICE = new ShipThreatScanService();
   public static final TaovGameEventBus GAME_EVENT_BUS = new TaovGameEventBus();
}
