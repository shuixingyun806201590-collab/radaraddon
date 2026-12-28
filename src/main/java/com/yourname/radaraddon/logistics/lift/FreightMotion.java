package com.yourname.radaraddon.logistics.lift;

/**
 * One 20 Hz integrator for both the unattended manifest and its visible body. Units are
 * blocks/tick and degrees, with positive pitch up, positive yaw to the right from +Z.
 * Targets come from the route ledger. A truck may never round off a road corner.
 */
final class FreightMotion {
    static final int START = 0, RISE = 1, CRUISE = 2, LAND = 3, BRAKE = 4;
    private static final double GRAVITY = 9.81 / 400;
    private static final double GLIDE = Math.tan(Math.toRadians(4));
    double x, y, z, vx, vy, vz, yaw, pitch, roll, pitchRate, spin, deckY;
    double airspeedLimit, brakeForce, brakeSpeed, roadSpeed;
    double departureYaw, diversionDistance;
    int stage, age, crashTicks, circuit;
    boolean reached;

    void launch(double x, double y, double z, double tx, double tz) {
        this.x = x;
        this.y = deckY = y;
        this.z = z;
        departureYaw = yaw = heading(tx - x, tz - z);
    }

    /** A destroyed destination diverts the existing vehicle. Preserve position, velocity and damage. */
    void recall(FreightKind kind) {
        reached = false;
        if (kind == FreightKind.HELICOPTER && stage == LAND) {
            phase(CRUISE);
        } else if (kind == FreightKind.PLANE) {
            departureYaw = yaw;
            // Compute the length on the first resumed tick, when the home runway is available.
            circuit = -1;
            airspeedLimit = 1.35;
            if (stage == BRAKE) {
                deckY = y;
                phase(START);
            } else if (stage == LAND) {
                phase(CRUISE);
            }
        }
    }

    void step(FreightKind kind, double tx, double ty, double tz, boolean last, double speed,
              double targetVx, double targetVy, double targetVz) {
        reached = false;
        if (!(speed > 0)) {
            vx = vy = vz = 0;
            roadSpeed = 0;
            return;
        }
        age++;
        double dx = tx - x, dz = tz - z;
        if (kind == FreightKind.PLANE && last) {
            if (circuit == -1) {
                diversionDistance = Math.hypot(dx, dz);
                circuit = 1;
            }
            double usable = Math.max(0, Math.hypot(dx, dz) - 80);
            // Nearby or steep airports need a traffic pattern to gain clearance and line up with the runway.
            // This changes the steering target only. All phases still integrate normal lift, bank and braking.
            if (airspeedLimit == 0 && (usable == 0 || ty - deckY > usable * .14 || deckY - ty > usable * GLIDE)) {
                circuit = 1;
                airspeedLimit = 1.35;
            }
            if (circuit > 0 && circuit < 4) {
                double forward = circuit < 3 ? diversionDistance + Math.max(420, (ty - deckY + 40) / .16 + 180) : 0;
                double cross = circuit > 1 ? Math.max(870, (deckY - ty + 40) / GLIDE + 300) : 0;
                double a = Math.toRadians(departureYaw);
                dx += -Math.sin(a) * forward + Math.cos(a) * cross;
                dz += Math.cos(a) * forward + Math.sin(a) * cross;
                last = false;
            }
        }
        double dist = Math.hypot(dx, dz);
        double turn = dist < .01 ? 0 : angle(heading(dx, dz) - yaw);
        if (kind == FreightKind.TRUCK) {
            drive(dx, ty, dz, dist, turn, speed, last);
        } else if (kind == FreightKind.HELICOPTER) {
            hover(dx, ty, dz, dist, turn, speed, last, targetVx, targetVy, targetVz);
        } else {
            fly(dx, ty, dz, dist, turn, speed, last);
            if (circuit > 0 && circuit < 4 && reached) {
                circuit++;
                reached = false;
            }
        }
        x += vx;
        y += vy;
        z += vz;
    }

    private void drive(double dx, double ty, double dz, double dist, double turn, double speed, boolean last) {
        // The first point in a stored route is often also its departure point.
        if (stage == START && dist > 1e-5) {
            yaw = angle(yaw + turn);
            turn = 0;
            phase(CRUISE);
        }
        double old = roadSpeed;
        if (Math.abs(turn) >= 65 && dist > .001) {
            yaw = angle(yaw + cap(turn, 5.5));
            vx = vy = vz = roadSpeed = 0;
            dampRoad(0, 0);
            return;
        }
        double desired = last ? Math.min(speed, Math.sqrt(.056 * dist)) : speed;
        double next = approach(old, desired, .028);
        roadSpeed = next;
        double share = dist < .0001 ? 1 : Math.min(1, next / dist);
        vx = dx * share;
        vz = dz * share;
        vy = (ty - y) * share;
        double steer = cap(turn, 5.5);
        yaw = angle(yaw + steer);
        // Initial grade estimate for unbuilt roads, corrected at the four axles when available.
        double nod = 85 * (next - old);
        double grade = Math.toDegrees(Math.atan2(vy, Math.max(.15, next)));
        dampRoad(grade + nod, -steer * next);
        reached = share >= 1;
    }

    void suspension(double leftFront, double rightFront, double leftRear, double rightRear,
                    double wheelbase, double track) {
        double mean = (leftFront + rightFront + leftRear + rightRear) * .25;
        double grade = Math.toDegrees(Math.atan2((leftFront + rightFront - leftRear - rightRear) * .5, wheelbase));
        double bank = Math.toDegrees(Math.atan2((leftFront + leftRear - rightFront - rightRear) * .5, track));
        double lift = cap((mean - y) * .48, .36);
        y += lift;
        vy += lift;
        pitch += .28 * (cap(grade, 20) - pitch);
        roll += .28 * (cap(bank, 14) - roll);
    }

    private void dampRoad(double grade, double bank) {
        pitch += .16 * (cap(grade, 20) - pitch);
        roll += .16 * (cap(bank, 14) - roll);
    }

    private void hover(double dx, double ty, double dz, double dist, double turn, double speed, boolean last,
                       double targetVx, double targetVy, double targetVz) {
        if (stage == START) {
            spin = Math.min(1, age / 40.0);
            if (spin >= 1) phase(RISE);
            return;
        }
        if (stage == RISE) {
            // Deck velocity is inherited at launch. Hold for 1.5 s after reaching take-off height.
            vy = approach(vy, cap((deckY + 9 - y) * .16, .30), .026);
            if (Math.abs(deckY + 9 - y) > .15) age = 0;
            if (age >= 30) phase(CRUISE);
            return;
        }
        double cruise = Math.min(2.5, speed);
        double desired = last ? Math.min(cruise, Math.min(dist * .065, Math.sqrt(.047 * dist))) : cruise;
        double fraction = dist > 1e-5 ? Math.min(1, desired / dist) : 0;
        double follow = last ? Math.max(0, 1 - dist / 100) : 0;
        double goalX = dx * fraction + targetVx * follow, goalZ = dz * fraction + targetVz * follow;
        double accel = Math.min(1, .027 / Math.max(1e-5, Math.hypot(goalX - vx, goalZ - vz)));
        vx += (goalX - vx) * accel;
        vz += (goalZ - vz) * accel;
        double steer = cap(turn, 2.4);
        if (dist > 1) yaw = angle(yaw + steer);
        boolean braking = last && dist <= Math.max(22, cruise * cruise / .047 + 8);
        double speedRatio = Math.min(1, Math.hypot(vx - targetVx * follow, vz - targetVz * follow) / cruise);
        nose((braking ? 9 : -10) * speedRatio);
        roll = approach(roll, cap(-steer * 5 * speedRatio, 15), .75);
        boolean settled = dist < 1 && Math.hypot(vx - targetVx, vz - targetVz) < .085;
        if (last && settled && stage == CRUISE) phase(LAND);
        double goal = Math.max(deckY, ty) + 62;
        if (last) goal = Math.min(goal, ty + 7 + .26 * dist);
        if (stage == LAND) goal = ty;
        double sink = stage == LAND && y - ty < 6 ? .15 : .38;
        vy = approach(vy, cap((goal - y) * .135, sink) + targetVy * follow, .028);
        if (!last) {
            reached = dist <= Math.max(1.5, cruise);
        } else if (stage == LAND && dist < .30 && Math.abs(ty - y) < .08) {
            vx = dx;
            vy = ty - y;
            vz = dz;
            reached = true;
        }
    }

    private void fly(double dx, double ty, double dz, double dist, double turn, double speed, boolean last) {
        // A short hop cannot spend most of its length accelerating and braking at cruise speed.
        if (airspeedLimit == 0) airspeedLimit = last ? Math.min(3.5, Math.sqrt(dist * .006)) : 3.5;
        double cruise = Math.max(.45, Math.min(airspeedLimit, speed));
        double vr = Math.max(.36, Math.min(1.35, cruise * .62));
        double approach = Math.min(cruise, vr * 1.06);
        double brakeRun = approach * approach / .032;
        double v = Math.hypot(vx, vz);
        if (stage == START) {
            double mass = 30, thrust = .019 * mass, drag = thrust / (cruise * cruise);
            v += (thrust - drag * v * v) / mass;
            vy = deckY - y;
            if (v >= vr) nose(12);
            double cl = GRAVITY / (vr * vr * Math.toRadians(9));
            double lift = cl * v * v * Math.toRadians(pitch);
            if (lift > GRAVITY) {
                vy = Math.min(.04, lift - GRAVITY);
                phase(RISE);
            }
        } else if (stage == BRAKE) {
            // v^2 = 2 a s. Integrate the mean speed over a tick for a constant brake force.
            double step = Math.min(dist, Math.max(.001, brakeSpeed - brakeForce * .5));
            brakeSpeed = Math.max(0, brakeSpeed - brakeForce);
            vx = dist > 0 ? step * dx / dist : 0;
            vz = dist > 0 ? step * dz / dist : 0;
            vy = ty - y;
            nose(0);
            roll = approach(roll, 0, 1.5);
            reached = dist <= step + 1e-6;
            return;
        } else {
            double runway = Math.max(0, dist - brakeRun);
            double glide = GLIDE * runway;
            // Match the descending glide path before crossing it. Account for residual upward speed.
            double closing = Math.max(0, vy + v * GLIDE);
            if (last && stage != LAND && Math.abs(turn) < .5 && y - ty + closing * closing / (.025 * 2) >= glide) phase(LAND);
            if (stage == RISE && y - deckY >= 25) phase(CRUISE);
            if (stage == CRUISE) {
                double limit = Math.toDegrees(GRAVITY * Math.tan(Math.toRadians(33)) / Math.max(.35, v));
                double steer = cap(turn, limit);
                yaw = angle(yaw + steer);
                double radius = v / Math.max(1e-8, Math.abs(Math.toRadians(steer)));
                double bank = Math.toDegrees(Math.atan(v * v / (GRAVITY * radius)));
                roll = approach(roll, -Math.signum(steer) * bank, 1.5);
            }
            double aim = Math.max(ty, deckY) + (circuit > 0 ? 32 : 95);
            if (stage == LAND) {
                v = approach(v, approach, .021);
                roll = approach(roll, 0, 1.6);
                double flare = Math.max(0, 1 - glide / 5);
                double altitude = ty + glide * (1 - .6 * flare * flare);
                double targetVy = cap((altitude - y) * .22 - v * GLIDE * (1 - .65 * flare), .44);
                vy = approach(vy, targetVy, .025);
                nose(-4 + 10 * flare);
                if (y + vy < ty + .035) {
                    phase(BRAKE);
                    brakeSpeed = v;
                    brakeForce = v * v / Math.max(.001, 2 * (dist - v));
                    vy = ty - y;
                }
            } else {
                v = approach(v, cruise, .012);
                double desired = Math.min(v * .213, cap((aim - y) * .056, .55));
                vy = approach(vy, desired, .018);
                nose(stage == RISE ? 12 : Math.toDegrees(Math.atan2(vy, v)));
            }
        }
        if (dist <= v && last) {
            vx = dx;
            vz = dz;
            vy = ty - y;
            reached = true;
        } else {
            double radians = Math.toRadians(yaw);
            vx = -Math.sin(radians) * v;
            vz = Math.cos(radians) * v;
            reached = !last && dist <= Math.max(2, v);
        }
    }

    boolean crash(FreightKind kind, double floor) {
        crashTicks++;
        spin = Math.max(0, spin - .033);
        boolean airborne = kind != FreightKind.TRUCK && y > floor + .02;
        vx *= airborne ? .987 : .85;
        vz *= airborne ? .987 : .85;
        if (airborne) {
            pitch = approach(pitch, -60, 2);
            roll = angle(roll + 4);
            vy = Math.max(floor - y, vy - GRAVITY);
        } else vy = 0;
        x += vx;
        y += vy;
        z += vz;
        return crashTicks >= 115 || (!airborne && crashTicks >= 16);
    }

    private void phase(int next) {
        stage = next;
        age = 0;
    }

    private void nose(double target) {
        pitchRate += .054 * (target - pitch) - .38 * pitchRate;
        pitch += pitchRate;
    }

    private static double heading(double dx, double dz) {
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    private static double angle(double degrees) {
        return degrees - Math.floor((degrees + 180) / 360) * 360;
    }

    private static double cap(double value, double max) {
        return Math.max(-max, Math.min(max, value));
    }

    private static double approach(double from, double goal, double delta) {
        return from + cap(goal - from, delta);
    }
}
