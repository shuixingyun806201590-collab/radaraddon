package com.verr1.taov.foundation.threat_eval;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

@JsonAutoDetect(
   fieldVisibility = Visibility.ANY,
   getterVisibility = Visibility.NONE,
   isGetterVisibility = Visibility.NONE,
   setterVisibility = Visibility.NONE
)
@JsonIgnoreProperties(
   ignoreUnknown = true
)
public class ShipThreatSnapshot {
   private Map<String, ThreatEntry> byPos = new HashMap<>();
   private EnumMap<ThreatCategory, ThreatStats> byCategory = new EnumMap<>(ThreatCategory.class);
   private Map<String, ThreatStats> byBlockId = new HashMap<>();
   private Map<String, ThreatSectionSummary> bySection = new HashMap<>();
   private double totalScore = 0.0;

   public Collection<ThreatEntry> entries() {
      this.ensureInitialized();
      return this.byPos.values();
   }

   public int entryCount() {
      this.ensureInitialized();
      return this.byPos.size();
   }

   public int sectionCount() {
      this.ensureInitialized();
      return this.bySection.size();
   }

   @Nullable
   public ThreatEntry get(BlockPos pos) {
      this.ensureInitialized();
      return this.byPos.get(ThreatKeyUtils.positionKey(pos));
   }

   public void put(ThreatEntry entry) {
      this.ensureInitialized();
      String positionKey = ThreatKeyUtils.positionKey(entry.blockPos());
      ThreatEntry previous = this.byPos.remove(positionKey);
      if (previous != null) {
         this.subtract(previous);
      }

      ThreatEntry stored = entry.copy();
      this.byPos.put(positionKey, stored);
      this.add(stored);
   }

   public void remove(BlockPos pos) {
      this.ensureInitialized();
      ThreatEntry removed = this.byPos.remove(ThreatKeyUtils.positionKey(pos));
      if (removed != null) {
         this.subtract(removed);
      }
   }

   public void clear() {
      this.ensureInitialized();
      this.byPos.clear();
      this.byCategory.clear();
      this.byBlockId.clear();
      this.bySection.clear();
      this.totalScore = 0.0;
   }

   public int countOf(ThreatCategory category) {
      this.ensureInitialized();
      ThreatStats stats = this.byCategory.get(category);
      return stats == null ? 0 : stats.count();
   }

   public double scoreOf(ThreatCategory category) {
      this.ensureInitialized();
      ThreatStats stats = this.byCategory.get(category);
      return stats == null ? 0.0 : stats.score();
   }

   public double totalScore() {
      return this.totalScore;
   }

   public double offensiveScore() {
      return this.scoreOf(ThreatCategory.RACK) + this.scoreOf(ThreatCategory.CANNON) + this.scoreOf(ThreatCategory.AUTOCANNON);
   }

   public double resourceScore() {
      return this.scoreOf(ThreatCategory.RESOURCE);
   }

   public double weaknessScore() {
      return this.scoreOf(ThreatCategory.WEAKNESS);
   }

   public ThreatSectionSummary sectionSummary(int sectionX, int sectionY, int sectionZ) {
      this.ensureInitialized();
      ThreatSectionSummary summary = this.bySection.get(ThreatKeyUtils.sectionKey(sectionX, sectionY, sectionZ));
      return summary == null ? new ThreatSectionSummary(sectionX, sectionY, sectionZ) : summary.copy();
   }

   public List<BlockPos> positionsInSection(int sectionX, int sectionY, int sectionZ, @Nullable ThreatCategory category) {
      this.ensureInitialized();
      List<BlockPos> positions = new ArrayList<>();

      for (ThreatEntry entry : this.byPos.values()) {
         if (entry.sectionX() == sectionX && entry.sectionY() == sectionY && entry.sectionZ() == sectionZ && (category == null || entry.category() == category)
            )
          {
            positions.add(entry.blockPos());
         }
      }

      return positions;
   }

   public ShipThreatSnapshot copy() {
      this.ensureInitialized();
      ShipThreatSnapshot copy = new ShipThreatSnapshot();
      copy.totalScore = this.totalScore;

      for (Entry<String, ThreatEntry> entry : this.byPos.entrySet()) {
         copy.byPos.put(entry.getKey(), entry.getValue().copy());
      }

      for (Entry<ThreatCategory, ThreatStats> entry : this.byCategory.entrySet()) {
         copy.byCategory.put(entry.getKey(), entry.getValue().copy());
      }

      for (Entry<String, ThreatStats> entry : this.byBlockId.entrySet()) {
         copy.byBlockId.put(entry.getKey(), entry.getValue().copy());
      }

      for (Entry<String, ThreatSectionSummary> entry : this.bySection.entrySet()) {
         copy.bySection.put(entry.getKey(), entry.getValue().copy());
      }

      return copy;
   }

   private void add(ThreatEntry entry) {
      this.totalScore = this.totalScore + entry.weight();
      this.byCategory.computeIfAbsent(entry.category(), key -> new ThreatStats()).add(entry.weight());
      this.byBlockId.computeIfAbsent(entry.blockId(), key -> new ThreatStats()).add(entry.weight());
      String sectionKey = entry.sectionKey();
      ThreatSectionSummary section = this.bySection.get(sectionKey);
      if (section == null) {
         section = new ThreatSectionSummary(entry.sectionX(), entry.sectionY(), entry.sectionZ());
         this.bySection.put(sectionKey, section);
      }

      section.add(entry);
   }

   private void subtract(ThreatEntry entry) {
      this.totalScore = Math.max(0.0, this.totalScore - entry.weight());
      ThreatStats categoryStats = this.byCategory.get(entry.category());
      if (categoryStats != null) {
         categoryStats.remove(entry.weight());
         if (categoryStats.isEmpty()) {
            this.byCategory.remove(entry.category());
         }
      }

      ThreatStats blockStats = this.byBlockId.get(entry.blockId());
      if (blockStats != null) {
         blockStats.remove(entry.weight());
         if (blockStats.isEmpty()) {
            this.byBlockId.remove(entry.blockId());
         }
      }

      ThreatSectionSummary section = this.bySection.get(entry.sectionKey());
      if (section != null) {
         section.remove(entry);
         if (section.isEmpty()) {
            this.bySection.remove(entry.sectionKey());
         }
      }
   }

   private void ensureInitialized() {
      if (this.byPos == null) {
         this.byPos = new HashMap<>();
      }

      if (this.byCategory == null) {
         this.byCategory = new EnumMap<>(ThreatCategory.class);
      }

      if (this.byBlockId == null) {
         this.byBlockId = new HashMap<>();
      }

      if (this.bySection == null) {
         this.bySection = new HashMap<>();
      }
   }
}
