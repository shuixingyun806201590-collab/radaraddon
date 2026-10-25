package com.verr1.taov.foundation.threat_eval;

import net.minecraft.core.BlockPos;

final class ThreatKeyUtils {
   private ThreatKeyUtils() {
   }

   static String positionKey(BlockPos pos) {
      return pos.m_123341_() + "," + pos.m_123342_() + "," + pos.m_123343_();
   }

   static String sectionKey(int sectionX, int sectionY, int sectionZ) {
      return sectionX + "," + sectionY + "," + sectionZ;
   }
}
