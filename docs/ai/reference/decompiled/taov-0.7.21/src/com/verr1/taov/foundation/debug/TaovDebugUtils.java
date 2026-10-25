package com.verr1.taov.foundation.debug;

import com.mojang.logging.LogUtils;
import com.verr1.taov.TaovServer;
import java.awt.Color;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;
import org.joml.Vector3ic;

public class TaovDebugUtils {
   public static final ILogger LOGGER = ILogger.of(LogUtils.getLogger());

   public static void safeRenderBox(Vector3dc position, Object token, Color color, int time) {
      safeRenderBox(position, 0.5, token, color, time);
   }

   public static void safeRenderBox(Vector3dc position, double size, Object token, Color color, int time) {
      TaovServer.RENDER_DISPATCHER.renderBox(position, size, (double)time, color.getRGB(), token.hashCode());
   }

   public static void safeRenderLine(Vector3dc start, Vector3dc end, double size, Object token, Color color) {
      TaovServer.RENDER_DISPATCHER.renderLine(start, end, size, color.getRGB(), token);
   }

   public static void safeRenderPath(@Nullable List<Vector3i> path, Color color, Object token, int time) {
      if (path != null) {
         for (int i = 0; i < path.size(); i++) {
            safeRenderBox(new Vector3d((Vector3ic)path.get(i)).add(0.0, 5.0, 0.0), token + "_" + i, color, time);
         }
      }
   }
}
