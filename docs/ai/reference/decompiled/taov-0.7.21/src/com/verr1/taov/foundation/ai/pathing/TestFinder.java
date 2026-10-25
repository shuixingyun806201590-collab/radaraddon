package com.verr1.taov.foundation.ai.pathing;

import com.simibubi.create.CreateClient;
import com.simibubi.create.foundation.utility.Color;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.pathing.data.Waypoint;
import com.verr1.taov.foundation.ai.pathing.visprm.VisPrmCoroutine;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

public class TestFinder {
   public static List<Waypoint> path;
   public static BlockPos start;
   public static IWorld world;
   public static BlockPos end;

   public static void init(ServerLevel level) {
      world = IWorld.ofLoaded(level);
   }

   public static void setEnd(BlockPos end) {
      TestFinder.end = end;
   }

   public static void setStart(BlockPos start) {
      TestFinder.start = start;
   }

   public static void start() {
      if (world != null && start != null && end != null) {
         path = VisPrmCoroutine.navigate(
            new Waypoint((double)start.m_123341_(), (double)start.m_123343_()), new Waypoint((double)end.m_123341_(), (double)end.m_123343_()), world
         );
         TestVisPrm.init(
            new Waypoint((double)start.m_123341_(), (double)start.m_123343_()), new Waypoint((double)end.m_123341_(), (double)end.m_123343_()), world
         );
      }
   }

   public static void clientTick() {
      if (path != null && start != null) {
         for (Waypoint node : path) {
            unsafeRenderNode((int)node.x(), start.m_123342_(), (int)node.z(), node.toString());
         }
      }
   }

   public static void unsafeRenderNode(int x, int y, int z, String slot) {
      AABB box = new AABB(-0.5, -0.5, -0.5, 0.5, 0.5, 0.5).m_82386_((double)x, (double)y, (double)z);
      CreateClient.OUTLINER.showAABB(slot, box, 4).colored(Color.RED).lineWidth(0.0625F);
   }
}
