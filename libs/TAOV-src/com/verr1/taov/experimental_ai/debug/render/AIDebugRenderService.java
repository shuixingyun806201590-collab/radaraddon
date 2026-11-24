package com.verr1.taov.experimental_ai.debug.render;

import com.verr1.taov.experimental_ai.debug.AirDebugLevels;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import java.awt.Color;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AIDebugRenderService {
   private static final AtomicInteger GLOBAL_ACTIVE_LEVEL = new AtomicInteger(1);
   private final String ownerLabel;
   private final String scopePrefix;
   private final Map<String, AIDebugRenderService.RenderEntry> frameEntries;
   private final AtomicLong currentTick;
   private final AtomicInteger activeLevel;
   private final EnumSet<AIDebugRenderChannel> enabledChannels;

   public AIDebugRenderService(String ownerLabel) {
      this(
         ownerLabel == null ? "air" : ownerLabel,
         "",
         new ConcurrentHashMap<>(),
         new AtomicLong(Long.MIN_VALUE),
         GLOBAL_ACTIVE_LEVEL,
         EnumSet.allOf(AIDebugRenderChannel.class)
      );
   }

   private AIDebugRenderService(
      String ownerLabel,
      String scopePrefix,
      Map<String, AIDebugRenderService.RenderEntry> frameEntries,
      AtomicLong currentTick,
      AtomicInteger activeLevel,
      EnumSet<AIDebugRenderChannel> enabledChannels
   ) {
      this.ownerLabel = ownerLabel;
      this.scopePrefix = scopePrefix;
      this.frameEntries = frameEntries;
      this.currentTick = currentTick;
      this.activeLevel = activeLevel;
      this.enabledChannels = enabledChannels;
   }

   public void beginTick(long gameTick) {
      this.currentTick.set(gameTick);
      this.frameEntries.clear();
   }

   public void clearFrame() {
      this.frameEntries.clear();
   }

   public void flush() {
      this.frameEntries.values().forEach(AIDebugRenderService.RenderEntry::render);
   }

   public int level() {
      return this.activeLevel.get();
   }

   public void setLevel(int level) {
      this.activeLevel.set(AirDebugLevels.clamp(level));
   }

   public static int globalLevel() {
      return GLOBAL_ACTIVE_LEVEL.get();
   }

   public static void setGlobalLevel(int level) {
      GLOBAL_ACTIVE_LEVEL.set(AirDebugLevels.clamp(level));
   }

   public void enable(AIDebugRenderChannel channel, boolean enabled) {
      if (channel != null) {
         if (enabled) {
            this.enabledChannels.add(channel);
         } else {
            this.enabledChannels.remove(channel);
         }
      }
   }

   public boolean accepts(@Nullable AIDebugRenderChannel channel, int level) {
      return channel != null && this.enabledChannels.contains(channel) ? Math.max(0, level) >= this.activeLevel.get() : false;
   }

   public AIDebugRenderService scope(String scope) {
      if (scope != null && !scope.isBlank()) {
         String normalized = scope.trim();
         String nextPrefix = this.scopePrefix.isBlank() ? normalized : this.scopePrefix + "." + normalized;
         return new AIDebugRenderService(this.ownerLabel, nextPrefix, this.frameEntries, this.currentTick, this.activeLevel, this.enabledChannels);
      } else {
         return this;
      }
   }

   public void point(int level, AIDebugRenderChannel channel, String key, Vector3dc position, double size, Color color, int time, String... labels) {
      if (this.accepts(channel, level) && position != null) {
         String fullKey = this.qualify(key);
         this.frameEntries
            .put(
               fullKey,
               new AIDebugRenderService.PointEntry(
                  this.tokenOf(fullKey), new Vector3d(position), Math.max(0.05, size), this.safeColor(color), Math.max(1, time)
               )
            );
      }
   }

   public void line(int level, AIDebugRenderChannel channel, String key, Vector3dc start, Vector3dc end, double width, Color color, String... labels) {
      if (this.accepts(channel, level) && start != null && end != null) {
         String fullKey = this.qualify(key);
         this.frameEntries
            .put(
               fullKey,
               new AIDebugRenderService.LineEntry(this.tokenOf(fullKey), new Vector3d(start), new Vector3d(end), Math.max(0.1, width), this.safeColor(color))
            );
      }
   }

   public void arrow(
      int level, AIDebugRenderChannel channel, String key, Vector3dc origin, Vector3dc direction, double length, double width, Color color, String... labels
   ) {
      if (this.accepts(channel, level) && origin != null && direction != null) {
         Vector3d dir = new Vector3d(direction);
         if (!(dir.lengthSquared() < 1.0E-8)) {
            dir.normalize(length);
            Vector3d end = new Vector3d(origin).add(dir);
            String fullKey = this.qualify(key);
            this.frameEntries
               .put(fullKey, new AIDebugRenderService.ArrowEntry(this.tokenOf(fullKey), new Vector3d(origin), end, Math.max(0.1, width), this.safeColor(color)));
         }
      }
   }

   public void polyline(int level, AIDebugRenderChannel channel, String key, List<? extends Vector3dc> points, double width, Color color, String... labels) {
      if (this.accepts(channel, level) && points != null && points.size() >= 2) {
         List<Vector3d> copied = new ArrayList<>(points.size());

         for (Vector3dc point : points) {
            if (point != null) {
               copied.add(new Vector3d(point));
            }
         }

         if (copied.size() >= 2) {
            String fullKey = this.qualify(key);
            this.frameEntries
               .put(fullKey, new AIDebugRenderService.PolylineEntry(this.tokenOf(fullKey), List.copyOf(copied), Math.max(0.1, width), this.safeColor(color)));
         }
      }
   }

   private String qualify(String key) {
      String normalized = key != null && !key.isBlank() ? key.trim() : "<unnamed>";
      return this.scopePrefix.isBlank() ? normalized : this.scopePrefix + "." + normalized;
   }

   private String tokenOf(String qualifiedKey) {
      return this.ownerLabel + ":" + qualifiedKey;
   }

   private Color safeColor(@Nullable Color color) {
      return color == null ? Color.WHITE : color;
   }

   private static record ArrowEntry(String token, Vector3d origin, Vector3d end, double width, Color color) implements AIDebugRenderService.RenderEntry {
      @Override
      public void render() {
         TaovDebugUtils.safeRenderLine(this.origin, this.end, this.width, this.token + ":shaft", this.color);
         TaovDebugUtils.safeRenderBox(this.end, Math.max(0.15, this.width * 0.18), this.token + ":tip", this.color, 2);
      }
   }

   private static record LineEntry(String token, Vector3d start, Vector3d end, double width, Color color) implements AIDebugRenderService.RenderEntry {
      @Override
      public void render() {
         TaovDebugUtils.safeRenderLine(this.start, this.end, this.width, this.token, this.color);
      }
   }

   private static record PointEntry(String token, Vector3d position, double size, Color color, int time) implements AIDebugRenderService.RenderEntry {
      @Override
      public void render() {
         TaovDebugUtils.safeRenderBox(this.position, this.size, this.token, this.color, this.time);
      }
   }

   private static record PolylineEntry(String token, List<Vector3d> points, double width, Color color) implements AIDebugRenderService.RenderEntry {
      @Override
      public void render() {
         Vector3d previous = null;

         for (int i = 0; i < this.points.size(); i++) {
            Vector3d current = this.points.get(i);
            if (previous != null) {
               TaovDebugUtils.safeRenderLine(previous, current, this.width, this.token + ":seg:" + i, this.color);
            }

            previous = current;
         }
      }
   }

   private interface RenderEntry {
      void render();
   }
}
