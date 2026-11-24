package com.verr1.taov.experimental_naval.weapon.mount;

public record NavalBatteryAutonomySnapshot(
   NavalBatteryAutonomyLevel supportedLevel,
   NavalBatteryAutonomyLevel activeLevel,
   boolean canTrackIndependently,
   boolean canSolveLeadIndependently,
   boolean canFireIndependently
) {
   public NavalBatteryAutonomySnapshot(
      NavalBatteryAutonomyLevel supportedLevel,
      NavalBatteryAutonomyLevel activeLevel,
      boolean canTrackIndependently,
      boolean canSolveLeadIndependently,
      boolean canFireIndependently
   ) {
      supportedLevel = supportedLevel == null ? NavalBatteryAutonomyLevel.MANUAL_TRACK : supportedLevel;
      activeLevel = activeLevel == null ? NavalBatteryAutonomyLevel.MANUAL_TRACK : activeLevel;
      if (activeLevel.ordinal() > supportedLevel.ordinal()) {
         activeLevel = supportedLevel;
      }

      canTrackIndependently = canTrackIndependently || activeLevel.ordinal() >= NavalBatteryAutonomyLevel.AUTO_AIM.ordinal();
      canSolveLeadIndependently = canSolveLeadIndependently || activeLevel.ordinal() >= NavalBatteryAutonomyLevel.AUTO_AIM.ordinal();
      canFireIndependently = canFireIndependently || activeLevel.ordinal() >= NavalBatteryAutonomyLevel.AUTO_FIRE.ordinal();
      this.supportedLevel = supportedLevel;
      this.activeLevel = activeLevel;
      this.canTrackIndependently = canTrackIndependently;
      this.canSolveLeadIndependently = canSolveLeadIndependently;
      this.canFireIndependently = canFireIndependently;
   }
}
