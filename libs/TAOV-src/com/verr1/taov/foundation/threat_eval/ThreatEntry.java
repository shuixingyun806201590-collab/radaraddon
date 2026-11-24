package com.verr1.taov.foundation.threat_eval;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

@JsonAutoDetect(
   fieldVisibility = Visibility.ANY,
   getterVisibility = Visibility.NONE,
   isGetterVisibility = Visibility.NONE,
   setterVisibility = Visibility.NONE
)
@JsonIgnoreProperties(
   ignoreUnknown = true
)
public class ThreatEntry {
   private int x;
   private int y;
   private int z;
   private String blockId = "";
   private ThreatCategory category = ThreatCategory.WEAKNESS;
   private double weight = 0.0;
   private int sectionX;
   private int sectionY;
   private int sectionZ;

   public ThreatEntry() {
   }

   public ThreatEntry(@NotNull BlockPos pos, @NotNull String blockId, @NotNull ThreatCategory category, double weight, int sectionX, int sectionY, int sectionZ) {
      this.x = pos.m_123341_();
      this.y = pos.m_123342_();
      this.z = pos.m_123343_();
      this.blockId = blockId;
      this.category = category;
      this.weight = Math.max(0.0, weight);
      this.sectionX = sectionX;
      this.sectionY = sectionY;
      this.sectionZ = sectionZ;
   }

   public BlockPos blockPos() {
      return new BlockPos(this.x, this.y, this.z);
   }

   public String blockId() {
      return this.blockId;
   }

   public ThreatCategory category() {
      return this.category;
   }

   public double weight() {
      return this.weight;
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

   public String sectionKey() {
      return ThreatKeyUtils.sectionKey(this.sectionX, this.sectionY, this.sectionZ);
   }

   public ThreatEntry copy() {
      return new ThreatEntry(this.blockPos(), this.blockId, this.category, this.weight, this.sectionX, this.sectionY, this.sectionZ);
   }
}
