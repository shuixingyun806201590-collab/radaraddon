package com.verr1.taov.experimental_island.debug;

import com.mojang.logging.LogUtils;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.HorizontalBounds;
import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.JobId;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import java.awt.Color;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.slf4j.Logger;

public final class IslandDebugService {
   private static final Logger LOGGER = LogUtils.getLogger();
   private static final int HISTORY_LIMIT = 256;
   private static final IslandDebugService NOOP = new IslandDebugService("noop", true);
   private static volatile boolean enabled = false;
   private static volatile boolean logEnabled = true;
   private static volatile boolean renderEnabled = true;
   private static volatile int activeLevel = 2;
   private static final EnumSet<IslandDebugChannel> enabledChannels = EnumSet.allOf(IslandDebugChannel.class);
   private final String dimensionId;
   private final boolean noOp;
   private final Map<Long, IslandDebugSession> sessions = new ConcurrentHashMap<>();

   public IslandDebugService(ServerLevel level) {
      this(level == null ? "unknown" : level.m_46472_().m_135782_().toString(), false);
   }

   private IslandDebugService(String dimensionId, boolean noOp) {
      this.dimensionId = dimensionId == null ? "unknown" : dimensionId;
      this.noOp = noOp;
   }

   public static IslandDebugService noop() {
      return NOOP;
   }

   public static synchronized void setEnabled(boolean value) {
      enabled = value;
   }

   public static boolean isEnabled() {
      return enabled;
   }

   public static synchronized void setLogEnabled(boolean value) {
      logEnabled = value;
   }

   public static boolean isLogEnabled() {
      return logEnabled;
   }

   public static synchronized void setRenderEnabled(boolean value) {
      renderEnabled = value;
   }

   public static boolean isRenderEnabled() {
      return renderEnabled;
   }

   public static synchronized void setLevel(int level) {
      activeLevel = IslandDebugLevels.clamp(level);
   }

   public static int level() {
      return activeLevel;
   }

   public static synchronized void setChannelEnabled(IslandDebugChannel channel, boolean value) {
      if (channel != null) {
         if (value) {
            enabledChannels.add(channel);
         } else {
            enabledChannels.remove(channel);
         }
      }
   }

   public static synchronized boolean isChannelEnabled(IslandDebugChannel channel) {
      return channel != null && enabledChannels.contains(channel);
   }

   public static synchronized String describeSettings() {
      String channels = enabledChannels.stream().map(IslandDebugChannel::id).sorted().reduce((left, right) -> left + ", " + right).orElse("<none>");
      return "enabled="
         + enabled
         + ", log="
         + logEnabled
         + ", render="
         + renderEnabled
         + ", level="
         + IslandDebugLevels.nameOf(activeLevel)
         + "("
         + activeLevel
         + "), channels=["
         + channels
         + "]";
   }

   public boolean accepts(IslandDebugChannel channel, int level) {
      if (this.noOp || !enabled || channel == null) {
         return false;
      } else {
         return !isChannelEnabled(channel) ? false : IslandDebugLevels.clamp(level) >= activeLevel;
      }
   }

   public void clear() {
      this.sessions.clear();
   }

   public List<IslandDebugEvent> recentEvents(IslandId islandId) {
      if (islandId == null) {
         return List.of();
      } else {
         IslandDebugSession session = this.sessions.get(islandId.value());
         return session == null ? List.of() : session.recentEvents();
      }
   }

   public void record(
      long gameTime,
      int level,
      IslandDebugChannel channel,
      @Nullable IslandId islandId,
      @Nullable BuildingId buildingId,
      @Nullable JobId jobId,
      String source,
      String format,
      Object... args
   ) {
      if (this.accepts(channel, level)) {
         String message = this.formatMessage(format, args);
         IslandDebugEvent event = new IslandDebugEvent(gameTime, level, channel, islandId, buildingId, jobId, source, message);
         if (islandId != null) {
            this.sessions.computeIfAbsent(islandId.value(), ignored -> new IslandDebugSession(islandId, 256)).append(event);
         }

         if (logEnabled) {
            LOGGER.info(this.formatEvent(event));
         }
      }
   }

   public void point(int level, IslandDebugChannel channel, IslandId islandId, String key, BlockPos position, Color color, int ttl) {
      this.point(level, channel, islandId, key, position, 0.35, color, ttl);
   }

   public void point(int level, IslandDebugChannel channel, IslandId islandId, String key, BlockPos position, double size, Color color, int ttl) {
      if (renderEnabled && this.accepts(channel, level) && islandId != null && position != null) {
         TaovDebugUtils.safeRenderBox(
            this.centerOf(position), Math.max(0.05, size), this.token(islandId, channel, key), this.safeColor(color), Math.max(1, ttl)
         );
      }
   }

   public void line(int level, IslandDebugChannel channel, IslandId islandId, String key, BlockPos start, BlockPos end, double width, Color color) {
      if (renderEnabled && this.accepts(channel, level) && islandId != null && start != null && end != null) {
         TaovDebugUtils.safeRenderLine(
            this.centerOf(start), this.centerOf(end), Math.max(0.1, width), this.token(islandId, channel, key), this.safeColor(color)
         );
      }
   }

   public void cells(int level, IslandDebugChannel channel, IslandId islandId, String key, Collection<BlockPos> positions, Color color, int ttl, int limit) {
      if (renderEnabled && this.accepts(channel, level) && islandId != null && positions != null && !positions.isEmpty()) {
         int index = 0;

         for (BlockPos position : positions) {
            if (position != null) {
               this.point(level, channel, islandId, key + ":cell:" + index, position, 0.22, color, ttl);
               if (++index >= Math.max(1, limit)) {
                  break;
               }
            }
         }
      }
   }

   public void horizontalBounds(int level, IslandDebugChannel channel, IslandId islandId, String key, HorizontalBounds bounds, double y, Color color, int ttl) {
      if (renderEnabled && this.accepts(channel, level) && islandId != null && bounds != null) {
         Color safe = this.safeColor(color);
         Vector3d northWest = new Vector3d((double)bounds.minX(), y, (double)bounds.minZ());
         Vector3d northEast = new Vector3d((double)bounds.maxX() + 1.0, y, (double)bounds.minZ());
         Vector3d southEast = new Vector3d((double)bounds.maxX() + 1.0, y, (double)bounds.maxZ() + 1.0);
         Vector3d southWest = new Vector3d((double)bounds.minX(), y, (double)bounds.maxZ() + 1.0);
         String token = this.token(islandId, channel, key);
         TaovDebugUtils.safeRenderLine(northWest, northEast, 0.12, token + ":n", safe);
         TaovDebugUtils.safeRenderLine(northEast, southEast, 0.12, token + ":e", safe);
         TaovDebugUtils.safeRenderLine(southEast, southWest, 0.12, token + ":s", safe);
         TaovDebugUtils.safeRenderLine(southWest, northWest, 0.12, token + ":w", safe);
         TaovDebugUtils.safeRenderBox(
            new Vector3d((double)bounds.minX() + (double)bounds.width() / 2.0, y, (double)bounds.minZ() + (double)bounds.depth() / 2.0),
            0.12,
            token + ":center",
            safe,
            Math.max(1, ttl)
         );
      }
   }

   private String token(IslandId islandId, IslandDebugChannel channel, String key) {
      String safeKey = key != null && !key.isBlank() ? key.trim() : "<unnamed>";
      return "island-debug:" + this.dimensionId + ":" + islandId.value() + ":" + channel.id() + ":" + safeKey;
   }

   private String formatEvent(IslandDebugEvent event) {
      return String.format(
         Locale.ROOT,
         "[island-debug][dim=%s][tick=%d][level=%s][channel=%s][island=%s][building=%s][job=%s][source=%s] %s",
         this.dimensionId,
         event.gameTime(),
         IslandDebugLevels.nameOf(event.level()),
         event.channel().id(),
         event.islandId() == null ? "-" : Long.toString(event.islandId().value()),
         this.shortId(event.buildingId() == null ? null : event.buildingId().value()),
         this.shortId(event.jobId() == null ? null : event.jobId().value()),
         event.source(),
         event.message()
      );
   }

   private String formatMessage(String format, Object... args) {
      if (format == null || format.isBlank()) {
         return "";
      } else {
         return args != null && args.length != 0 ? String.format(Locale.ROOT, format, args) : format;
      }
   }

   private String shortId(@Nullable String value) {
      if (value != null && !value.isBlank()) {
         return value.length() <= 8 ? value : value.substring(0, 8);
      } else {
         return "-";
      }
   }

   private Color safeColor(@Nullable Color color) {
      return color == null ? Color.WHITE : color;
   }

   private Vector3d centerOf(BlockPos pos) {
      return new Vector3d((double)pos.m_123341_() + 0.5, (double)pos.m_123342_() + 0.5, (double)pos.m_123343_() + 0.5);
   }
}
