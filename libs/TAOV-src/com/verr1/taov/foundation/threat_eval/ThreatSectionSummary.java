package com.verr1.taov.foundation.threat_eval;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import java.util.EnumMap;
import java.util.Map.Entry;

@JsonAutoDetect(
   fieldVisibility = Visibility.ANY,
   getterVisibility = Visibility.NONE,
   isGetterVisibility = Visibility.NONE,
   setterVisibility = Visibility.NONE
)
@JsonIgnoreProperties(
   ignoreUnknown = true
)
public class ThreatSectionSummary {
   private int sectionX;
   private int sectionY;
   private int sectionZ;
   private int totalCount = 0;
   private double totalScore = 0.0;
   private EnumMap<ThreatCategory, ThreatStats> categories = new EnumMap<>(ThreatCategory.class);

   public ThreatSectionSummary() {
   }

   public ThreatSectionSummary(int sectionX, int sectionY, int sectionZ) {
      this.sectionX = sectionX;
      this.sectionY = sectionY;
      this.sectionZ = sectionZ;
   }

   public void add(ThreatEntry entry) {
      this.ensureInitialized();
      this.totalCount++;
      this.totalScore = this.totalScore + entry.weight();
      this.categories.computeIfAbsent(entry.category(), key -> new ThreatStats()).add(entry.weight());
   }

   public void remove(ThreatEntry entry) {
      this.ensureInitialized();
      this.totalCount = Math.max(0, this.totalCount - 1);
      this.totalScore = Math.max(0.0, this.totalScore - entry.weight());
      ThreatStats stats = this.categories.get(entry.category());
      if (stats != null) {
         stats.remove(entry.weight());
         if (stats.isEmpty()) {
            this.categories.remove(entry.category());
         }
      }
   }

   public int totalCount() {
      return this.totalCount;
   }

   public double totalScore() {
      return this.totalScore;
   }

   public int sectionX() {
      return this.sectionX;
   }

   public int sectionY() {
      return this.sectionY;
   }

   public int sectionZ() {
      return this.sectionZ;
   }

   public ThreatStats statsFor(ThreatCategory category) {
      this.ensureInitialized();
      ThreatStats stats = this.categories.get(category);
      return stats == null ? new ThreatStats() : stats.copy();
   }

   public boolean isEmpty() {
      return this.totalCount <= 0 || this.totalScore <= 1.0E-6;
   }

   public ThreatSectionSummary copy() {
      this.ensureInitialized();
      ThreatSectionSummary copy = new ThreatSectionSummary(this.sectionX, this.sectionY, this.sectionZ);
      copy.totalCount = this.totalCount;
      copy.totalScore = this.totalScore;

      for (Entry<ThreatCategory, ThreatStats> entry : this.categories.entrySet()) {
         copy.categories.put(entry.getKey(), entry.getValue().copy());
      }

      return copy;
   }

   private void ensureInitialized() {
      if (this.categories == null) {
         this.categories = new EnumMap<>(ThreatCategory.class);
      }
   }
}
