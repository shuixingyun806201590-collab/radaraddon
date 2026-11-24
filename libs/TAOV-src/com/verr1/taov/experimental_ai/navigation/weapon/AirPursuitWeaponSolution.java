package com.verr1.taov.experimental_ai.navigation.weapon;

public record AirPursuitWeaponSolution(AirWeaponLeadSolution lead, double signedAxisError, double signedLateralError, double signedClosingError, String reason) {
   public AirPursuitWeaponSolution(AirWeaponLeadSolution lead, double signedAxisError, double signedLateralError, double signedClosingError, String reason) {
      lead = lead == null ? new AirWeaponLeadSolution(null, null, null, 0.0, 0.0, 0.0, false, false, "pursuit_missing_lead") : lead;
      reason = reason != null && !reason.isBlank() ? reason : lead.reason();
      this.lead = lead;
      this.signedAxisError = signedAxisError;
      this.signedLateralError = signedLateralError;
      this.signedClosingError = signedClosingError;
      this.reason = reason;
   }
}
