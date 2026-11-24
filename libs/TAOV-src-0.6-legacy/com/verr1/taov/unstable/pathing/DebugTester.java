package com.verr1.taov.unstable.pathing;

import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.unstable.pathing.dubins.DubinsCalculator;
import com.verr1.taov.unstable.pathing.path.IPath;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class DebugTester {
   public static final Color[] colors = new Color[]{
      new Color(16711680), new Color(65280), new Color(255), new Color(16776960), new Color(16711935), new Color(65535), new Color(16777215)
   };
   public static IPath currentPath = null;
   public static Vector3d currentStart = new Vector3d();
   public static Vector3d currentStartHeading = new Vector3d();
   public static Vector3d currentEnd = new Vector3d();
   public static Vector3d currentEndHeading = new Vector3d();
   public static double radius = 10.0;

   public static void clientTick() {
      Player p = Minecraft.m_91087_().f_91074_;
      if (currentPath != null && p != null) {
         double delta = currentPath.length() / 60.0;

         for (int i = 0; i < 60; i++) {
            Vector3dc point = currentPath.point(delta * (double)i);
            Vector3dc pointForward = currentPath.point(delta * (double)(i - 1));
            ControlCraftClient.CLIENT_LERPED_OUTLINER
               .showLine("debug_line_" + i, ValkyrienSkies.toMinecraft(point), ValkyrienSkies.toMinecraft(pointForward), 10)
               .colored(colors[i % colors.length].getRGB());
         }

         Vector3dc close = currentPath.closestTo(ValkyrienSkies.toJOML(p.m_20182_()));
         ClientOutliner.drawOutline(ValkyrienSkies.toMinecraft(MathUtils.centerWithRadius(close, 1.0)), Color.RED.getRGB(), "debug_close_target", 4.0, 0.0625);
      }
   }

   public static void compute() {
      currentPath = DubinsCalculator.dubinsMatchStart(currentStart, currentStartHeading, currentEnd, currentEndHeading, radius);
   }

   public static void setStart(Vector3dc start, Vector3dc startHeading) {
      currentStart.set(start);
      currentStartHeading.set(startHeading);
      compute();
   }

   public static void setEnd(Vector3dc end, Vector3dc endHeading) {
      currentEnd.set(end);
      currentEndHeading.set(endHeading);
      compute();
   }

   public static void setRadius(double r) {
      radius = r;
      compute();
   }
}
