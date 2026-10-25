package com.verr1.taov.foundation.threat_eval;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;

@JsonAutoDetect(
   fieldVisibility = Visibility.ANY,
   getterVisibility = Visibility.NONE,
   isGetterVisibility = Visibility.NONE,
   setterVisibility = Visibility.NONE
)
@JsonIgnoreProperties(
   ignoreUnknown = true
)
public class ThreatStats {
   private int count = 0;
   private double score = 0.0;

   public ThreatStats() {
   }

   public ThreatStats(int count, double score) {
      this.count = Math.max(0, count);
      this.score = Math.max(0.0, score);
   }

   public int count() {
      return this.count;
   }

   public double score() {
      return this.score;
   }

   public void add(double weight) {
      this.count++;
      this.score = this.score + Math.max(0.0, weight);
   }

   public void remove(double weight) {
      this.count = Math.max(0, this.count - 1);
      this.score = Math.max(0.0, this.score - Math.max(0.0, weight));
   }

   public boolean isEmpty() {
      return this.count <= 0 || this.score <= 1.0E-6;
   }

   public ThreatStats copy() {
      return new ThreatStats(this.count, this.score);
   }
}
