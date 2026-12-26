package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.eo.OpticalTuning;
import com.yourname.radaraddon.radar.EoHeadAimRules;
import net.minecraft.world.phys.Vec3;

/** A fixed shortlist keeps raycast costs independent of the number of objects in view. */
final class FlightPhotoPickCone {
    private static final double TANGENT = Math.tan(Math.toRadians(2.0));
    private static final double LATERAL_LIMIT = 60.0;
    private static final int CAPACITY = 3;
    final FlightPhotoPick[] best = new FlightPhotoPick[CAPACITY];
    private final double[] scores = new double[CAPACITY];
    private final Vec3 eye, axis;
    private final double threshold;

    FlightPhotoPickCone(Vec3 eye, Vec3 unitAxis, double zoom) {
        this.eye = eye;
        this.axis = unitAxis;
        double tangent = TANGENT / Math.max(1, zoom);
        threshold = tangent * tangent;
        java.util.Arrays.fill(scores, Double.POSITIVE_INFINITY);
    }

    /** Compare squared screen-space displacement, so zooming in shrinks the world-space acceptance cone. */
    double score(Vec3 p) {
        return score(p, false);
    }

    // The extra pin list is independent of the 64-block VS ray grid. Keep the same apparent radius at 5 km.
    double score(Vec3 p, boolean recognized) {
        double dx = p.x - eye.x, dy = p.y - eye.y, dz = p.z - eye.z;
        double forward = dx * axis.x + dy * axis.y + dz * axis.z;
        double d2 = dx * dx + dy * dy + dz * dz;
        if (!(forward > 0 && d2 >= EoHeadAimRules.MIN_RANGE * EoHeadAimRules.MIN_RANGE
                && d2 <= OpticalTuning.ACQUIRE_RANGE * OpticalTuning.ACQUIRE_RANGE)) return Double.POSITIVE_INFINITY;
        double off2 = Math.max(0, d2 - forward * forward);
        return (recognized || off2 <= LATERAL_LIMIT * LATERAL_LIMIT) && off2 <= threshold * forward * forward
                ? off2 / (forward * forward) : Double.POSITIVE_INFINITY;
    }

    double limit() { return scores[CAPACITY - 1]; }

    void offer(FlightPhotoPick candidate, double score) {
        if (!(score < limit())) return;
        for (FlightPhotoPick p : best) if (candidate.same(p)) return;
        int i = CAPACITY - 1;
        while (i > 0 && score < scores[i - 1]) {
            best[i] = best[i - 1];
            scores[i] = scores[i - 1];
            --i;
        }
        best[i] = candidate;
        scores[i] = score;
    }
}
