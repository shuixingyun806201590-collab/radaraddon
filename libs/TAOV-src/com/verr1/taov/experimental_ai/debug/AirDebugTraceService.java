package com.verr1.taov.experimental_ai.debug;

import com.verr1.taov.foundation.debug.TaovDebugUtils;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirDebugTraceService {
   private static final Object NULL_VALUE = new Object();
   private static final AtomicInteger GLOBAL_ACTIVE_LEVEL = new AtomicInteger(2);
   private final String ownerLabel;
   private final String scopePrefix;
   private final Map<String, Object> lastValues;
   private final AtomicLong currentTick;
   private final AtomicInteger activeLevel;

   public AirDebugTraceService(String ownerLabel) {
      this(ownerLabel == null ? "air" : ownerLabel, "", new ConcurrentHashMap<>(), new AtomicLong(Long.MIN_VALUE), GLOBAL_ACTIVE_LEVEL);
   }

   private AirDebugTraceService(String ownerLabel, String scopePrefix, Map<String, Object> lastValues, AtomicLong currentTick, AtomicInteger activeLevel) {
      this.ownerLabel = ownerLabel;
      this.scopePrefix = scopePrefix;
      this.lastValues = lastValues;
      this.currentTick = currentTick;
      this.activeLevel = activeLevel;
   }

   public void beginTick(long gameTick) {
      this.currentTick.set(gameTick);
   }

   public AirDebugTraceService scope(String scope) {
      if (scope != null && !scope.isBlank()) {
         String normalized = scope.trim();
         String nextPrefix = this.scopePrefix.isBlank() ? normalized : this.scopePrefix + "." + normalized;
         return new AirDebugTraceService(this.ownerLabel, nextPrefix, this.lastValues, this.currentTick, this.activeLevel);
      } else {
         return this;
      }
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

   public boolean observe(int level, String key, @Nullable Object value, String... messages) {
      return this.observe(level, key, value, AirDebugValueComparators.EXACT, messages);
   }

   public boolean observe(int level, String key, @Nullable Object value, AirDebugValueComparator comparator, String... messages) {
      String fullKey = this.qualify(key);
      Object currentValue = this.snapshot(value);
      boolean hadPrevious = this.lastValues.containsKey(fullKey);
      Object previousValue = hadPrevious ? this.lastValues.get(fullKey) : null;
      boolean same = hadPrevious
         && (
            comparator == null
               ? AirDebugValueComparators.EXACT.same(this.unwrap(previousValue), this.unwrap(currentValue))
               : comparator.same(this.unwrap(previousValue), this.unwrap(currentValue))
         );
      if (same) {
         return false;
      } else {
         this.lastValues.put(fullKey, currentValue);
         if (!this.enabledFor(level)) {
            return true;
         } else {
            TaovDebugUtils.LOGGER
               .info(
                  "[AirDebug][{}][{}][L{}][{}] {} -> {}{}",
                  this.ownerLabel,
                  this.currentTick.get(),
                  level,
                  fullKey,
                  hadPrevious ? this.formatValue(this.unwrap(previousValue)) : "<unset>",
                  this.formatValue(this.unwrap(currentValue)),
                  this.formatMessages(messages)
               );
            return true;
         }
      }
   }

   public void event(int level, String key, String... messages) {
      if (this.enabledFor(level)) {
         String fullKey = this.qualify(key);
         TaovDebugUtils.LOGGER
            .info("[AirDebug][{}][{}][L{}][{}] event{}", this.ownerLabel, this.currentTick.get(), level, fullKey, this.formatMessages(messages));
      }
   }

   public void clearHistory() {
      this.lastValues.clear();
   }

   private String qualify(String key) {
      String normalized = key != null && !key.isBlank() ? key.trim() : "<unnamed>";
      return this.scopePrefix.isBlank() ? normalized : this.scopePrefix + "." + normalized;
   }

   private boolean enabledFor(int level) {
      return Math.max(0, level) >= this.activeLevel.get();
   }

   private Object snapshot(@Nullable Object value) {
      if (value == null) {
         return NULL_VALUE;
      } else if (value instanceof Vector3dc vector) {
         return new Vector3d(vector);
      } else if (value instanceof CharSequence sequence) {
         return sequence.toString();
      } else {
         return value instanceof List<?> list ? List.copyOf(list) : value;
      }
   }

   @Nullable
   private Object unwrap(@Nullable Object value) {
      return value == NULL_VALUE ? null : value;
   }

   private String formatValue(@Nullable Object value) {
      if (value == null) {
         return "null";
      } else {
         return value instanceof Vector3dc vector ? String.format("(%.3f, %.3f, %.3f)", vector.x(), vector.y(), vector.z()) : value.toString();
      }
   }

   private String formatMessages(String... messages) {
      if (messages != null && messages.length != 0) {
         StringJoiner joiner = new StringJoiner(" | ", " | ", "");

         for (String message : messages) {
            if (message != null && !message.isBlank()) {
               joiner.add(message.trim());
            }
         }

         return joiner.length() == 0 ? "" : joiner.toString();
      } else {
         return "";
      }
   }
}
