package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.munition.BombBallistics;
import com.yourname.radaraddon.munition.BombDrag;

/** AI JDAM: correct the predicted impact, not a fixed-speed line-of-sight velocity.
 * The caller still applies BombBallistics.steer's fin/energy limit. No propulsion. */
public final class GaBombGuide {
    private GaBombGuide() {}

    public static TacV direction(TacV pos, TacV velocity, TacV target) {
        if (pos == null || velocity == null || target == null || !pos.finite()
                || !velocity.finite() || !target.finite() || velocity.len() < .01 || pos.y <= target.y) return null;
        double speed = velocity.len(), pitch = Math.atan2(velocity.y, velocity.flat().len());
        double yaw = Math.atan2(velocity.x, velocity.z), probe = .002;
        for (int i = 0; i < 4; i++) {
            double[] hit = hit(pos, speed, pitch, yaw, target.y);
            if (hit == null) return null;
            double ex = hit[0] - target.x, ez = hit[1] - target.z;
            if (Math.hypot(ex, ez) < .1) break;
            double[] a = hit(pos, speed, pitch + probe, yaw, target.y);
            double[] b = hit(pos, speed, pitch, yaw + probe, target.y);
            if (a == null || b == null) return null;
            double ax = (a[0] - hit[0]) / probe, az = (a[1] - hit[1]) / probe;
            double bx = (b[0] - hit[0]) / probe, bz = (b[1] - hit[1]) / probe;
            double det = ax * bz - az * bx;
            if (!Double.isFinite(det) || Math.abs(det) < 1e-8) return null;
            pitch += TacPlanner.clamp((-ex * bz + ez * bx) / det, -.15, .15);
            yaw += TacPlanner.clamp((-ez * ax + ex * az) / det, -.15, .15);
            pitch = TacPlanner.clamp(pitch, -Math.PI * .499, Math.PI * .49);
        }
        return axis(pitch, yaw);
    }

    private static TacV axis(double pitch, double yaw) {
        return new TacV(Math.cos(pitch) * Math.sin(yaw), Math.sin(pitch), Math.cos(pitch) * Math.cos(yaw));
    }
    private static double[] hit(TacV p, double speed, double pitch, double yaw, double y) {
        TacV v = axis(pitch, yaw).scale(speed);
        return BombBallistics.impact(p.x, p.y, p.z, v.x, v.y, v.z, y, BombDrag.LOW.k0, 600);
    }
}
