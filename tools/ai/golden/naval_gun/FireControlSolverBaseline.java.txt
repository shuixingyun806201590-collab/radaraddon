package com.yourname.radaraddon.firecontrol;

import net.minecraft.world.phys.Vec3;

/**
 * CBC 同构弹道求解（大口径穿甲等）。
 * <p>
 * 物理对齐 Create Big Cannons {@code AbstractCannonProjectile}：
 * <ul>
 *   <li>初速（格/tick）= charge（与 {@code shoot(..., chargesUsed, spread)} 一致）</li>
 *   <li>每 tick：{@code forces = -normalize(vel)*min(drag,|vel|) + (0, gravity, 0)}</li>
 *   <li>{@code pos += vel + 0.5*forces; vel += forces}</li>
 *   <li>AP 默认：gravity=-0.05，drag=0.01，非二次阻力</li>
 * </ul>
 */
public final class FireControlSolver {

    /** CBC AP 默认重力（向下为负，与 munition_properties 一致）。 */
    public static final double DEFAULT_GRAVITY = -0.05;
    /** CBC AP 线性阻力系数。 */
    public static final double DEFAULT_DRAG = 0.01;
    public static final boolean DEFAULT_QUADRATIC = false;
    public static final double DEFAULT_CHARGE = 4.0;
    /** 巨炮 8 包×6=48；CBC 钢通常不超过 24。 */
    public static final double MAX_MUZZLE = 48.0;
    /** @deprecated 旧 TAOV 保留系数；新代码用 {@link #DEFAULT_DRAG} */
    @Deprecated
    public static final double DEFAULT_CD = 0.99;

    public static final int MAX_FLIGHT_TICKS = 400;
    /** 远火箭等高抛弹道允许更长模拟（约 5000m / 高射界）。 */
    public static final int ABS_MAX_FLIGHT_TICKS = 1200;
    private static final double HIT_RADIUS = 2.5;

    private FireControlSolver() {}

    /** 兼容旧调用：gravity 取绝对值后按向下处理；cd&gt;0.5 时当作保留系数换成线性 drag。 */
    public static FireControlSolution solve(Vec3 gun, Vec3 gunVel, Vec3 target, Vec3 targetVel,
                                 double charge, double gravity, double cd) {
        double g = normalizeGravity(gravity);
        double drag = normalizeDrag(cd);
        return solveCbc(gun, gunVel, target, targetVel, charge, g, drag, DEFAULT_QUADRATIC);
    }

    public static FireControlSolution solveCbc(Vec3 gun, Vec3 gunVel, Vec3 target, Vec3 targetVel,
                                    double charge, double gravity, double drag, boolean quadratic) {
        return solveCbc(gun, gunVel, target, targetVel, charge, gravity, drag, quadratic, MAX_FLIGHT_TICKS);
    }

    public static FireControlSolution solveCbc(Vec3 gun, Vec3 gunVel, Vec3 target, Vec3 targetVel,
                                    double charge, double gravity, double drag, boolean quadratic,
                                    int maxTicks) {
        return solveCbc(gun, gunVel, target, targetVel, charge, gravity, drag, quadratic, maxTicks, false);
    }

    public static FireControlSolution solveCbc(Vec3 gun, Vec3 gunVel, Vec3 target, Vec3 targetVel,
                                    double charge, double gravity, double drag, boolean quadratic,
                                    int maxTicks, boolean preferHighAngle) {
        if (gun == null || target == null) return FireControlSolution.fail("无坐标");
        if (gunVel == null) gunVel = Vec3.ZERO;
        if (targetVel == null) targetVel = Vec3.ZERO;
        int cap = clampTicks(maxTicks);

        double n = Math.max(0.25, Math.min(MAX_MUZZLE, charge));
        double muzzle = n; // 格/tick
        double g = gravity == 0 ? DEFAULT_GRAVITY : (gravity > 0 ? -gravity : gravity);
        double d = drag <= 0 ? DEFAULT_DRAG : drag;

        double w = horizontal(gun, target);
        if (w < 1.0) w = 1.0;

        // 粗 ToF → 提前量，再迭代 2 次
        Vec3 lead = target;
        double pitch = 0, yaw = 0, tofSec = 0;
        boolean ok = false;
        String fail = "无解";

        for (int iter = 0; iter < 3; iter++) {
            double roughTof = estimateTofSec(gun, gunVel, lead, muzzle, g, d, quadratic, cap);
            lead = target.add(targetVel.scale(roughTof));

            double baseYaw = Math.toDegrees(Math.atan2(-(lead.x - gun.x), lead.z - gun.z));
            FireControlPitchResult pr = solvePitch(gun, gunVel, lead, muzzle, g, d, quadratic, baseYaw, cap, preferHighAngle);
            if (!pr.ok()) {
                fail = pr.reason();
                continue;
            }
            pitch = pr.pitchDeg();
            yaw = pr.yawDeg();
            tofSec = pr.tofTicks() / 20.0;
            lead = target.add(targetVel.scale(tofSec));
            ok = true;
            fail = "";
        }

        if (!ok) return FireControlSolution.fail(fail);

        // 最终再解一次对准 lead
        double baseYaw = Math.toDegrees(Math.atan2(-(lead.x - gun.x), lead.z - gun.z));
        FireControlPitchResult pr = solvePitch(gun, gunVel, lead, muzzle, g, d, quadratic, baseYaw, cap, preferHighAngle);
        if (!pr.ok()) return FireControlSolution.fail(pr.reason());
        pitch = pr.pitchDeg();
        yaw = pr.yawDeg();
        tofSec = pr.tofTicks() / 20.0;
        w = horizontal(gun, lead);

        Vec3 dir = aimDirection(yaw, pitch);
        double pipDist = Math.max(24.0, Math.min(w, 220.0));
        Vec3 aimPoint = gun.add(dir.scale(pipDist));

        return new FireControlSolution(true, pitch, yaw, w, tofSec, aimPoint, lead, "");
    }

    /** MC 朝向：yaw=atan2(-x,z)，pitch 正=仰 */
    public static Vec3 aimDirection(double yawDeg, double pitchDeg) {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double cosP = Math.cos(pitch);
        return new Vec3(-Math.sin(yaw) * cosP, Math.sin(pitch), Math.cos(yaw) * cosP);
    }

    /** CBC 初速：charge 药量 = 格/tick（与 shoot 一致）。 */
    public static double muzzleSpeed(double charge) {
        return Math.max(0.25, Math.min(MAX_MUZZLE, charge));
    }

    static double normalizeGravity(double gravity) {
        if (gravity == 0) return DEFAULT_GRAVITY;
        return gravity > 0 ? -gravity : gravity;
    }

    /** 旧 cd 保留系数 → 线性 drag；已是小系数则原样。 */
    static double normalizeDrag(double cdOrDrag) {
        if (cdOrDrag <= 0) return DEFAULT_DRAG;
        if (cdOrDrag > 0.5) return Math.min(0.2, 1.0 - cdOrDrag); // 0.989 → 0.011
        return cdOrDrag;
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    static int clampTicks(int maxTicks) {
        if (maxTicks <= 0) return MAX_FLIGHT_TICKS;
        return Math.max(8, Math.min(ABS_MAX_FLIGHT_TICKS, maxTicks));
    }

    private static double estimateTofSec(Vec3 gun, Vec3 gunVel, Vec3 tgt,
                                        double muzzle, double g, double drag, boolean quadratic, int maxTicks) {
        double w = horizontal(gun, tgt);
        double yaw = Math.toDegrees(Math.atan2(-(tgt.x - gun.x), tgt.z - gun.z));
        double dy = tgt.y - gun.y;
        double guess = Math.toDegrees(Math.atan2(dy, w));
        FireControlSimHit hit = simulate(gun, gunVel, tgt, muzzle, guess, yaw, g, drag, quadratic, maxTicks);
        if (hit.ticks() > 0) return hit.ticks() / 20.0;
        return w / Math.max(1.0, muzzle * 20.0);
    }

    private static FireControlPitchResult solvePitch(Vec3 gun, Vec3 gunVel, Vec3 tgt,
                                          double muzzle, double g, double drag, boolean quadratic,
                                          double yawHint, int maxTicks, boolean preferHighAngle) {
        double w = horizontal(gun, tgt);
        double dy = tgt.y - gun.y;
        double los = Math.toDegrees(Math.atan2(dy, w));

        double lo;
        double hi;
        if (preferHighAngle) {
            lo = 45.0;
            hi = 85.0;
        } else {
            lo = Math.max(-35, los - 25);
            hi = Math.min(44.9, Math.max(los + 5, 42));
        }

        double bestPitch = preferHighAngle ? Math.max(lo, los) : los;
        double bestMiss = Double.POSITIVE_INFINITY;
        int bestTicks = 0;
        double bestYaw = yawHint;

        for (double p = lo; p <= hi; p += 2.0) {
            FireControlSimHit h = simulate(gun, gunVel, tgt, muzzle, p, yawHint, g, drag, quadratic, maxTicks);
            if (h.miss() < bestMiss) {
                bestMiss = h.miss();
                bestPitch = p;
                bestTicks = h.ticks();
                bestYaw = h.yawUsed();
            }
        }
        double fineLo = Math.max(lo, bestPitch - 3);
        double fineHi = Math.min(hi, bestPitch + 3);
        for (double p = fineLo; p <= fineHi; p += 0.25) {
            FireControlSimHit h = simulate(gun, gunVel, tgt, muzzle, p, yawHint, g, drag, quadratic, maxTicks);
            if (h.miss() < bestMiss) {
                bestMiss = h.miss();
                bestPitch = p;
                bestTicks = h.ticks();
                bestYaw = h.yawUsed();
            }
        }
        if (preferHighAngle) {
            double xfLo = Math.max(lo, bestPitch - 0.4);
            double xfHi = Math.min(hi, bestPitch + 0.4);
            for (double p = xfLo; p <= xfHi + 1.0e-9; p += 0.05) {
                FireControlSimHit h = simulate(gun, gunVel, tgt, muzzle, p, yawHint, g, drag, quadratic, maxTicks);
                if (h.miss() < bestMiss) {
                    bestMiss = h.miss();
                    bestPitch = p;
                    bestTicks = h.ticks();
                    bestYaw = h.yawUsed();
                }
            }
        }
        for (double dyaw = -4; dyaw <= 4; dyaw += 0.5) {
            FireControlSimHit h = simulate(gun, gunVel, tgt, muzzle, bestPitch, yawHint + dyaw, g, drag, quadratic, maxTicks);
            if (h.miss() < bestMiss) {
                bestMiss = h.miss();
                bestTicks = h.ticks();
                bestYaw = h.yawUsed();
            }
        }

        if (!(bestMiss < 80.0) || bestTicks <= 0) {
            if (preferHighAngle) {
                return solvePitch(gun, gunVel, tgt, muzzle, g, drag, quadratic, yawHint, maxTicks, false);
            }
            return new FireControlPitchResult(false, 0, 0, 0, "弹道打不到");
        }
        if (Math.abs(bestPitch) > 85) {
            return new FireControlPitchResult(false, 0, 0, 0, "仰角超限");
        }
        return new FireControlPitchResult(true, bestPitch, bestYaw, bestTicks, "");
    }

    public static final String MAX_RANGE_HINT = "MAX RNG";

    /** 打得到就精确解；够不着则沿方位打最大仰角，ok=true 且 failReason={@link #MAX_RANGE_HINT}。 */
    public static FireControlSolution solveCbcOrMax(Vec3 gun, Vec3 gunVel, Vec3 target, Vec3 targetVel,
                                         double charge, double gravity, double drag, boolean quadratic) {
        return solveCbcOrMax(gun, gunVel, target, targetVel, charge, gravity, drag, quadratic, MAX_FLIGHT_TICKS);
    }

    public static FireControlSolution solveCbcOrMax(Vec3 gun, Vec3 gunVel, Vec3 target, Vec3 targetVel,
                                         double charge, double gravity, double drag, boolean quadratic,
                                         int maxTicks) {
        return solveCbcOrMax(gun, gunVel, target, targetVel, charge, gravity, drag, quadratic, maxTicks, false);
    }

    public static FireControlSolution solveCbcOrMax(Vec3 gun, Vec3 gunVel, Vec3 target, Vec3 targetVel,
                                         double charge, double gravity, double drag, boolean quadratic,
                                         int maxTicks, boolean preferHighAngle) {
        FireControlSolution s = solveCbc(gun, gunVel, target, targetVel, charge, gravity, drag, quadratic, maxTicks, preferHighAngle);
        if (s.ok()) return s;
        return maxRangeAlong(gun, gunVel, target, charge, gravity, drag, quadratic, maxTicks);
    }

    private static FireControlSolution maxRangeAlong(Vec3 gun, Vec3 gunVel, Vec3 target,
                                          double charge, double gravity, double drag, boolean quadratic,
                                          int maxTicks) {
        if (gun == null || target == null) return FireControlSolution.fail("无坐标");
        int cap = clampTicks(maxTicks);
        double muzzle = muzzleSpeed(charge);
        double g = gravity == 0 ? DEFAULT_GRAVITY : (gravity > 0 ? -gravity : gravity);
        double d = drag <= 0 ? DEFAULT_DRAG : drag;
        double yaw = Math.toDegrees(Math.atan2(-(target.x - gun.x), target.z - gun.z));
        Vec3 far = gun.add(aimDirection(yaw, 0).scale(6000));
        far = new Vec3(far.x, gun.y, far.z);
        double bestPitch = 45;
        double bestHorz = 0;
        int bestTicks = 40;
        for (double p = 15; p <= 60; p += 2.5) {
            FireControlSimHit h = simulate(gun, gunVel == null ? Vec3.ZERO : gunVel, far, muzzle, p, yaw, g, d, quadratic, cap);
            if (h.ticks() <= 0) continue;
            double est = muzzle * 20.0 * (h.ticks() / 20.0) * Math.cos(Math.toRadians(p));
            if (est > bestHorz) {
                bestHorz = est;
                bestPitch = p;
                bestTicks = h.ticks();
            }
        }
        Vec3 dir = aimDirection(yaw, bestPitch);
        double pip = Math.max(24.0, Math.min(Math.max(80.0, bestHorz), 220.0));
        Vec3 aimPoint = gun.add(dir.scale(pip));
        Vec3 lead = gun.add(dir.scale(Math.max(80.0, bestHorz)));
        return new FireControlSolution(true, bestPitch, yaw, Math.max(80.0, bestHorz), bestTicks / 20.0,
                aimPoint, lead, MAX_RANGE_HINT);
    }

    /**
     * 模拟飞行，返回相对目标最近点。
     * gunVel 加到初速上（本舰速度）。
     * 阻力 &lt; 1e-4 时走远火箭欧拉（先位移再 Vy+=g），与 {@code FarRocketOps.tickBallistic} 对齐。
     */
    static FireControlSimHit simulate(Vec3 gun, Vec3 gunVel, Vec3 tgt,
                           double muzzle, double pitchDeg, double yawDeg,
                           double gravity, double drag, boolean quadratic, int maxTicks) {
        if (!quadratic && drag > 0 && drag < 1.0e-4) {
            return simulateRocketEuler(gun, gunVel, tgt, muzzle, pitchDeg, yawDeg, gravity, maxTicks);
        }
        Vec3 dir = aimDirection(yawDeg, pitchDeg);
        Vec3 vel = dir.scale(muzzle).add(gunVel == null ? Vec3.ZERO : gunVel);
        double x = gun.x, y = gun.y, z = gun.z;
        double best = Double.POSITIVE_INFINITY;
        int bestT = 0;
        int cap = clampTicks(maxTicks);
        int limit = cap;

        for (int t = 0; t < limit; t++) {
            double speed = Math.sqrt(vel.x * vel.x + vel.y * vel.y + vel.z * vel.z);
            if (speed < 1e-6) break;

            double dragForce = drag;
            if (quadratic) dragForce *= speed;
            dragForce = Math.min(dragForce, speed);

            double fx = -vel.x / speed * dragForce;
            double fy = -vel.y / speed * dragForce + gravity;
            double fz = -vel.z / speed * dragForce;

            x += vel.x + 0.5 * fx;
            y += vel.y + 0.5 * fy;
            z += vel.z + 0.5 * fz;
            vel = new Vec3(vel.x + fx, vel.y + fy, vel.z + fz);

            double dx = x - tgt.x, dy = y - tgt.y, dz = z - tgt.z;
            double miss = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (miss < best) {
                best = miss;
                bestT = t + 1;
                if (miss <= HIT_RADIUS) break;
            }
            if (t > 8) {
                double hor = Math.sqrt(dx * dx + dz * dz);
                double gunHor = Math.sqrt((gun.x - tgt.x) * (gun.x - tgt.x) + (gun.z - tgt.z) * (gun.z - tgt.z));
                if (hor > gunHor + 40 && y < tgt.y - 30) break;
            }
            if (y < -2048) break;
        }
        return new FireControlSimHit(best, bestT, yawDeg);
    }

    /** 与远火箭一致：tick 先按当前速度位移，再 Vy += g。 */
    private static FireControlSimHit simulateRocketEuler(Vec3 gun, Vec3 gunVel, Vec3 tgt,
                                              double muzzle, double pitchDeg, double yawDeg,
                                              double gravity, int maxTicks) {
        Vec3 dir = aimDirection(yawDeg, pitchDeg);
        Vec3 vel = dir.scale(muzzle).add(gunVel == null ? Vec3.ZERO : gunVel);
        double x = gun.x, y = gun.y, z = gun.z;
        double best = Double.POSITIVE_INFINITY;
        int bestT = 0;
        int limit = clampTicks(maxTicks);
        for (int t = 0; t < limit; t++) {
            x += vel.x;
            y += vel.y;
            z += vel.z;
            double dx = x - tgt.x, dy = y - tgt.y, dz = z - tgt.z;
            double miss = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (miss < best) {
                best = miss;
                bestT = t + 1;
                if (miss <= HIT_RADIUS) break;
            }
            vel = new Vec3(vel.x, vel.y + gravity, vel.z);
            if (t > 8) {
                double hor = Math.sqrt(dx * dx + dz * dz);
                double gunHor = Math.sqrt((gun.x - tgt.x) * (gun.x - tgt.x) + (gun.z - tgt.z) * (gun.z - tgt.z));
                if (hor > gunHor + 40 && y < tgt.y - 30) break;
            }
            if (y < -2048) break;
        }
        return new FireControlSimHit(best, bestT, yawDeg);
    }

    /**
     * 把解算弹道采成世界坐标点列，给 CIC PPI / 射高副面用。
     * 物理与 {@link #simulate} / 远火箭欧拉同一套。
     */
    public static int sampleArc(Vec3 gun, Vec3 gunVel, Vec3 splashHint,
                                 double yawDeg, double pitchDeg, double muzzle,
                                 double gravity, double drag, boolean quadratic, int maxTicks,
                                 float[] ox, float[] oy, float[] oz, int maxSamples) {
        if (gun == null || ox == null || oy == null || oz == null || maxSamples < 2) return 0;
        int cap = Math.min(ox.length, Math.min(oy.length, Math.min(oz.length, maxSamples)));
        if (cap < 2) return 0;
        int limit = clampTicks(maxTicks);
        double g = gravity == 0 ? DEFAULT_GRAVITY : (gravity > 0 ? -gravity : gravity);
        double d = drag <= 0 ? DEFAULT_DRAG : drag;
        boolean rocket = !quadratic && d > 0 && d < 1.0e-4;
        Vec3 dir = aimDirection(yawDeg, pitchDeg);
        Vec3 vel = dir.scale(muzzleSpeed(muzzle)).add(gunVel == null ? Vec3.ZERO : gunVel);
        double x = gun.x, y = gun.y, z = gun.z;
        double tgtY = splashHint != null ? splashHint.y : gun.y;
        int stride = Math.max(1, limit / Math.max(8, cap - 2));
        int n = 0;
        n = putSample(ox, oy, oz, n, cap, x, y, z);
        boolean pastApex = false;
        double prevY = y;
        for (int t = 0; t < limit; t++) {
            if (rocket) {
                x += vel.x;
                y += vel.y;
                z += vel.z;
                vel = new Vec3(vel.x, vel.y + g, vel.z);
            } else {
                double speed = Math.sqrt(vel.x * vel.x + vel.y * vel.y + vel.z * vel.z);
                if (speed < 1e-6) break;
                double dragForce = d;
                if (quadratic) dragForce *= speed;
                dragForce = Math.min(dragForce, speed);
                double fx = -vel.x / speed * dragForce;
                double fy = -vel.y / speed * dragForce + g;
                double fz = -vel.z / speed * dragForce;
                x += vel.x + 0.5 * fx;
                y += vel.y + 0.5 * fy;
                z += vel.z + 0.5 * fz;
                vel = new Vec3(vel.x + fx, vel.y + fy, vel.z + fz);
            }
            if (y > prevY + 0.01) pastApex = true;
            prevY = y;
            boolean last = t + 1 == limit || y < -2048 || (pastApex && y < tgtY - 4);
            if (splashHint != null && t > 4) {
                double miss = Math.sqrt((x - splashHint.x) * (x - splashHint.x)
                        + (y - splashHint.y) * (y - splashHint.y)
                        + (z - splashHint.z) * (z - splashHint.z));
                if (miss <= HIT_RADIUS) last = true;
            }
            if (last || t % stride == 0) {
                n = putSample(ox, oy, oz, n, cap, x, y, z);
            }
            if (last) break;
        }
        if (n < 2) n = putSample(ox, oy, oz, n, cap, x, y, z);
        return n;
    }

    private static int putSample(float[] ox, float[] oy, float[] oz, int n, int cap,
                                  double x, double y, double z) {
        if (n >= cap) {
            ox[cap - 1] = (float) x;
            oy[cap - 1] = (float) y;
            oz[cap - 1] = (float) z;
            return cap;
        }
        ox[n] = (float) x;
        oy[n] = (float) y;
        oz[n] = (float) z;
        return n + 1;
    }
}
