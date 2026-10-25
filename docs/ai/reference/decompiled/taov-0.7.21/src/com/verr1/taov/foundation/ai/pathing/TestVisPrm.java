package com.verr1.taov.foundation.ai.pathing;

import com.google.common.graph.Graph;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.pathing.data.Waypoint;
import com.verr1.taov.foundation.ai.pathing.visprm.VisPrm;
import com.verr1.taov.foundation.ai.pathing.visprm.VisPrmCoroutine;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

public class TestVisPrm {
   public static VisPrm instance;
   public static Graph<Waypoint> wps;
   public static Waypoint latestClosest;

   public static void init(Waypoint start, Waypoint goal, IWorld world) {
      double distance = Math.hypot(goal.x() - start.x(), goal.z() - start.z());
      double centerX = (start.x() + goal.x()) / 2.0;
      double centerZ = (start.z() + goal.z()) / 2.0;
      int centerChunkX = (int)Math.floor(centerX / 16.0);
      int centerChunkZ = (int)Math.floor(centerZ / 16.0);
      int chunkRadius = (int)Math.ceil(distance / 16.0) + 1;
      instance = VisPrmCoroutine.computeNavigationGraph(centerChunkX, centerChunkZ, chunkRadius, world);
      wps = instance.constructGraph();
   }

   public static void clientTick() {
      if (instance != null) {
         Player p = Minecraft.m_91087_().f_91074_;
         if (p != null) {
            Waypoint playerPos = new Waypoint(p.m_20185_() - (double)instance.worldX(), p.m_20189_() - (double)instance.worldZ());
            Waypoint closest = instance.closestDirect(wps, playerPos);
            if (closest != null) {
               ;
            }
         }
      }
   }
}
