package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreGround;
import com.yourname.radaraddon.limb.core.CorePlanner;

/** Short horizon in the ship's world. One choice per scan, no terrain or world references retained. */
final class StalkerPath {
    static final int SCAN_TICKS = 5, LOOK = 6, S50_LOOK = 16;
    private static final double SIDE_STEP = Math.PI / 8;
    double x, z;
    boolean wall, valid, align;
    double roadX=Double.NaN,roadZ=Double.NaN;
    private double patrolX, patrolZ, lastX, lastZ;
    private int stuck;
    private boolean home;

    void choose(CoreGround ground, double px, double pz, double fx, double fz, double width, double maxRise,
                double tx, double tz, StalkerBrain brain, StalkerSense s) {
        choose(ground, px, pz, fx, fz, width, maxRise, tx, tz, brain, s, 0);
    }

    void choose(CoreGround ground, double px, double pz, double fx, double fz, double width, double maxRise,
                double tx, double tz, StalkerBrain brain, StalkerSense s, double s50FootSpan) {
        // S50's nose extends 9.4 blocks from the centre. Leave another six for turning and braking.
        boolean large = s50FootSpan > 0;
        int look = large ? S50_LOOK : LOOK;
        if (large) maxRise = Math.min(maxRise, CorePlanner.STEP_MAX);
        if (!home) {
            home = true;
            patrolX = lastX = px;
            patrolZ = lastZ = pz;
        }
        if (valid && Math.hypot(px-lastX, pz-lastZ) < .08) stuck++;
        else stuck = 0;
        lastX = px;
        lastZ = pz;
        double previousX = x, previousZ = z;
        valid = wall = align = false;
        double floor = ground.top(cell(px), cell(pz));
        if (!Double.isFinite(floor)) return;
        double dx = tx - px, dz = tz - pz, distance = Math.hypot(dx, dz);
        boolean enemy = Double.isFinite(distance) && distance > .05;
        boolean wounded = brain.state == StalkerBrain.CRIPPLED || s.lostLegs > 0;
        boolean exposed = enemy && (s.heavy || s.frontFire) && !(s.s50 && brain.state == StalkerBrain.ENGAGE);
        boolean flank = brain.state == StalkerBrain.FLANK || exposed;
        boolean back = brain.retreat || wounded;
        if (wounded) maxRise = Math.min(1.05, maxRise);
        for (int d = 1; d <= look; d++) {
            double top = ground.top(cell(px + fx*d), cell(pz + fz*d));
            if (!Double.isFinite(top) || top - floor > maxRise || top - floor < -2) {
                align = true;
                break;
            }
        }
        double side = brain.side < 0 ? -1 : 1;
        if (enemy) {
            dx /= distance;
            dz /= distance;
        } else {
            boolean ordered=Double.isFinite(roadX+roadZ);
            double homeX=(ordered?roadX:patrolX)-px, homeZ=(ordered?roadZ:patrolZ)-pz;
            double away=Math.hypot(homeX,homeZ);
            boolean returnHome = away > 18 || (wounded || ordered) && away > 3;
            dx = returnHome ? homeX / away : fx;
            dz = returnHome ? homeZ / away : fz;
        }
        // Bias relative to the threat, never drive into its forward arc to get around an obstacle.
        double toward = !enemy ? 1 : back ? -1 : flank ? exposed ? .25 : .56 : 1;
        double across = !enemy ? 0 : back ? .32 * side : flank ? side : 0;
        if (enemy && !wounded && !back && !s.heavy && brain.band==StalkerBrain.KITE) {
            toward = distance < 22 ? -.32 : distance > 34 ? .16 : -.06;
            across = side;
        }
        double bearing = Math.atan2(dz * toward + dx * across, dx * toward - dz * across);
        if (stuck > 5) bearing += side * 1.15;
        double best = Double.NEGATIVE_INFINITY;
        for (int k = 0; k <= 10; k++) {
            double a = ((k + 1) / 2) * (k % 2 == 0 ? -SIDE_STEP : SIDE_STEP);
            double ux = Math.cos(bearing+a), uz = Math.sin(bearing+a);
            double dot = ux * dx + uz * dz;
            if (enemy && !wounded && !s.heavy && brain.band==StalkerBrain.KITE && dot>.35) continue;
            if (enemy && (back && dot > -.2 || exposed && dot > .55)) continue;
            double score = -Math.abs(a) + .18 * (ux * previousX + uz * previousZ);
            boolean clear = true, climb = false;
            double centralGain = 0, padApproach = floor;
            // Sample both shoulders. A wall must offer a reachable top across the body, not a lone pillar.
            for (int lane = 0; lane < (large ? 5 : 3) && clear; lane++) {
                boolean pad = lane >= 3;
                double lateral = lane == 0 ? 0 : (lane % 2 == 1 ? 1 : -1) * (pad ? s50FootSpan : width);
                double last = pad ? padApproach : floor;
                // The two extra lanes only sample the coming footfalls outside the hull.
                for (int d = pad ? look - LOOK : 1; d <= look; d++) {
                    int cx = cell(px + ux*d - uz*lateral), cz = cell(pz + uz*d + ux*lateral);
                    double top = ground.top(cx, cz);
                    if (!Double.isFinite(top)) { clear = false; break; }
                    // The live top probe begins only 1.5 above the core. Continue out of a tall wall to its rim.
                    while (top - floor <= 8 && ground.solid(cx, (int)Math.ceil(top), cz)) top = Math.ceil(top) + 1;
                    double rise = top - last;
                    if (rise < (wounded ? -1.1 : -2.0) || top - floor > 8 || rise > maxRise
                            || ground.solid(cx, (int)Math.ceil(top)+1, cz)) { clear = false; break; }
                    if (rise > CorePlanner.STEP_MAX) {
                        if (back || brain.climb < .4) { clear = false; break; }
                        climb = true;
                    }
                    // A continuous uphill approach has already gained height before the outer pads arrive.
                    if (lane == 0 && d == look - LOOK - 1) padApproach = top;
                    last = top;
                }
                if (lane == 0) centralGain = last - floor;
                else if (Math.abs(last - floor - centralGain) > 2.0) clear = false;
            }
            if (!clear || climb && centralGain < 2.5) continue;
            if (climb) score -= .48;
            score += brain.high * Math.min(4, centralGain) * .55;
            if (brain.state == StalkerBrain.STALK || back || flank) {
                // Cover just outside either shoulder, preferably on the threat-facing side during a withdrawal.
                for (int sign = -1; sign <= 1; sign += 2) {
                    double offset = sign * (width + 1.25);
                    int cx = cell(px + ux*3 - uz*offset), cz = cell(pz + uz*3 + ux*offset);
                    if (ground.solid(cx, cell(floor+1.1), cz)) {
                        boolean protects = sign * (ux*dz - uz*dx) > 0;
                        score += back && protects ? .95 : .52;
                    }
                }
            }
            if (score > best) {
                best = score;
                valid = true;
                x = ux;
                z = uz;
                wall = climb;
            }
        }
    }

    private static int cell(double p) { return (int)Math.floor(p); }
}
