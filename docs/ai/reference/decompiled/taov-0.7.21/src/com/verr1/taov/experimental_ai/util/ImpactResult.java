package com.verr1.taov.experimental_ai.util;

import org.joml.Vector3d;

public record ImpactResult(Vector3d impact, double t, String status) {
   public ImpactResult(Vector3d impact, double t, String status) {
      impact = impact == null ? new Vector3d() : new Vector3d(impact);
      t = Math.max(0.0, t);
      status = status == null ? "no_solution" : status;
      this.impact = impact;
      this.t = t;
      this.status = status;
   }
}
