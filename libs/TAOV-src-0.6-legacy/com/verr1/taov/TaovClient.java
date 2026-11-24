package com.verr1.taov;

import com.verr1.taov.foundation.client.ShipSchematicHandler;
import com.verr1.taov.foundation.client.TaovClientHud;
import com.verr1.taov.foundation.client.TaovClientRenderer;
import com.verr1.taov.foundation.client.hud.ClientBallisticCompass;
import com.verr1.taov.foundation.client.hud.ClientMasterGoggle;
import com.verr1.taov.foundation.client.hud.ClientRadarView;
import com.verr1.taov.foundation.client.info_display.BlockInfoDisplay;
import com.verr1.taov.foundation.client.info_display.InfoDisplayProvider;
import com.verr1.taov.foundation.client.world.ClientImpactRenderer;
import com.verr1.taov.foundation.debug.render.ClientDbRenderer;
import com.verr1.taov.index.TaovPartialModels;
import com.verr1.taov.misc.track.ClusterQueryProxy;
import com.verr1.taov.misc.track.ProjectileTrackHandlerClient;

public class TaovClient {
   public static final ClusterQueryProxy CLUSTER_PROXY = new ClusterQueryProxy();
   public static final ClientDbRenderer RENDERER = new ClientDbRenderer();
   public static final ProjectileTrackHandlerClient PROJECTILE_TRACKER = new ProjectileTrackHandlerClient();
   public static final TaovClientRenderer WORLD_RENDERER = new TaovClientRenderer();
   public static final TaovClientHud WORLD_OBJECT_HUD = new TaovClientHud();
   public static final BlockInfoDisplay BLOCK_INFO_DISPLAY = new BlockInfoDisplay();
   public static final ClientMasterGoggle GOGGLE = new ClientMasterGoggle();
   public static final ClientBallisticCompass BALLISTIC_COMPASS = new ClientBallisticCompass();
   public static final ClientRadarView RADAR_VIEW = new ClientRadarView();
   public static final ClientImpactRenderer IMPACT_RENDERER = new ClientImpactRenderer();
   public static final ShipSchematicHandler SHIP_SCHEMATIC_HANDLER = new ShipSchematicHandler();

   public static void init() {
      TaovPartialModels.init();
      InfoDisplayProvider.register();
   }
}
