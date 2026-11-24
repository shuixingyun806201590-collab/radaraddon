package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatAvoidanceCorrection;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatAvoidanceProbeProfile;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatProbeDirectionProfile;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatTerrainCorrection;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatTerrainProbeProfile;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirPassabilityProfile;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirProjectileThreatProfile;

public final class FlatCommonIntentConfig {
   @AIModule("probeDirection")
   private final AirFlatProbeDirectionProfile probeDirection = new AirFlatProbeDirectionProfile();
   @AIModule("terrainProbe")
   private final AirFlatTerrainProbeProfile terrainProbe = new AirFlatTerrainProbeProfile();
   @AIModule("terrainCorrection")
   private final AirFlatTerrainCorrection terrainCorrection = new AirFlatTerrainCorrection();
   @AIModule("avoidanceProbe")
   private final AirFlatAvoidanceProbeProfile avoidanceProbe = new AirFlatAvoidanceProbeProfile();
   @AIModule("avoidanceCorrection")
   private final AirFlatAvoidanceCorrection avoidanceCorrection = new AirFlatAvoidanceCorrection();
   @AIModule("projectileThreat")
   private final AirProjectileThreatProfile projectileThreat = new AirProjectileThreatProfile();
   @AIModule("passability")
   private final AirPassabilityProfile passability = new AirPassabilityProfile();

   public AirFlatTerrainProbeProfile terrainProbe() {
      return this.terrainProbe;
   }

   public AirFlatProbeDirectionProfile probeDirection() {
      return this.probeDirection;
   }

   public AirFlatTerrainCorrection terrainCorrection() {
      return this.terrainCorrection;
   }

   public AirFlatAvoidanceProbeProfile avoidanceProbe() {
      return this.avoidanceProbe;
   }

   public AirFlatAvoidanceCorrection avoidanceCorrection() {
      return this.avoidanceCorrection;
   }

   public AirProjectileThreatProfile projectileThreat() {
      return this.projectileThreat;
   }

   public AirPassabilityProfile passability() {
      return this.passability;
   }
}
