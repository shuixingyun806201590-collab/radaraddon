package com.yourname.radaraddon.airstrike;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 中队AI——借鉴MC RTS Carrier的计数器状态机设计
 *
 * 核心设计：
 * - 状态转换用简单计数器（固定tick数）
 * - 航点队列：到达一个remove一个，自动去下一个
 * - 到达最后一个航点后无缝盘旋
 * - 编队跟随中队中心，不是独立移动
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/airstrike/SquadronAI.java
 */
public class SquadronAI {

    // ── 编队偏移（菱形） ──
    private static final double[][] FORMATION_OFFSETS = {
            {0, -1},       // 0: 领头
            {-1, 0}, {0, 0}, {1, 0},  // 1-3: 中线
            {-2, 1}, {-1, 1}, {0, 1}, {1, 1}, {2, 1},  // 4-8: 后线
    };

    // ── 主tick ──

    public static void tick(ServerLevel level) {
        for (Squadron sq : SquadronRegistry.getAll(level)) {
            if (sq.state == Squadron.State.LOST) continue;
            tickSquadron(sq);
        }
    }

    // ── 中队tick ──

    private static void tickSquadron(Squadron sq) {
        sq.stateTicks++;

        switch (sq.state) {
            case STANDBY -> tickStandby(sq);
            case TAKING_OFF -> tickTakingOff(sq);
            case FORMING_UP -> tickFormingUp(sq);
            case CRUISING -> tickCruising(sq);
            case RETURNING -> tickReturning(sq);
            case LANDING -> tickLanding(sq);
        }
    }

    // ── STANDBY ──

    private static void tickStandby(Squadron sq) {
        // 10架飞机排列在跑道起点后方
        double facingRad = Math.toRadians(sq.runwayFacing);
        Vec3 backDir = new Vec3(-Math.cos(facingRad), 0, -Math.sin(facingRad)).normalize();
        Vec3 sideDir = new Vec3(-Math.sin(facingRad), 0, Math.cos(facingRad)).normalize();

        for (int i = 0; i < Squadron.PLANES_PER_SQUADRON; i++) {
            SquadronPlane p = sq.planes.get(i);
            int row = i / 5;
            int col = i % 5;
            Vec3 offset = backDir.scale(8 + row * 6).add(sideDir.scale((col - 2) * 5));
            p.position = sq.runwayWorldPos.add(offset);
            p.velocity = Vec3.ZERO;
            p.visible = true;
            p.yaw = sq.runwayFacing;
            p.pitch = 0;
            p.roll = 0;
        }

        sq.x = sq.runwayWorldPos.x;
        sq.z = sq.runwayWorldPos.z;
        sq.holdX = sq.x;
        sq.holdZ = sq.z;
    }

    // ── TAKING_OFF ──

    private static void tickTakingOff(Squadron sq) {
        if (sq.stateTicks >= Squadron.LAUNCH_TICKS) {
            sq.state = Squadron.State.FORMING_UP;
            sq.stateTicks = 0;
            return;
        }

        double t = sq.stateTicks / Squadron.LAUNCH_TICKS;
        double runwayDirRad = Math.toRadians(sq.runwayFacing);
        Vec3 dir = new Vec3(Math.sin(runwayDirRad), 0, -Math.cos(runwayDirRad));

        // 中队中心沿跑道移动
        sq.x = sq.runwayWorldPos.x + dir.x * t * 200;
        sq.z = sq.runwayWorldPos.z + dir.z * t * 200;
        sq.y = 120.0D;

        // 10架飞机依次起飞
        for (int i = 0; i < Squadron.PLANES_PER_SQUADRON; i++) {
            SquadronPlane p = sq.planes.get(i);
            double planeT = Math.max(0, t * Squadron.PLANES_PER_SQUADRON - i);
            if (planeT <= 0) {
                p.visible = false;
                continue;
            }
            p.visible = true;
            p.position = sq.runwayWorldPos.add(dir.scale(planeT * 200));
            p.yaw = sq.runwayFacing;
            p.pitch = 0;
        }
    }

    // ── FORMING_UP ──

    private static void tickFormingUp(Squadron sq) {
        if (sq.stateTicks >= Squadron.FORM_UP_TICKS) {
            sq.state = Squadron.State.CRUISING;
            sq.stateTicks = 0;
            sq.beginOrbitFromCurrentPosition();
            return;
        }

        double t = sq.stateTicks / Squadron.FORM_UP_TICKS;

        // 中队中心在起飞结束位置
        for (int i = 0; i < Squadron.PLANES_PER_SQUADRON; i++) {
            SquadronPlane p = sq.planes.get(i);
            p.visible = true;

            // 目标编队位置
            Vec3 formPos = getFormationPosition(sq, i);
            // 从当前位置渐变到编队位置
            p.position = p.position.lerp(formPos, t);
            p.pitch = 0;
            p.roll = 0;

            // 朝向编队位置
            Vec3 toForm = formPos.subtract(p.position);
            if (toForm.lengthSqr() > 0.01) {
                double targetYaw = Math.toDegrees(Math.atan2(-toForm.x, toForm.z));
                p.yaw = (float) lerpAngle(p.yaw, targetYaw, 0.1);
            }
        }
    }

    // ── CRUISING ──

    private static void tickCruising(Squadron sq) {
        if (!sq.waypoints.isEmpty()) {
            // 有航点：朝下一个航点移动
            moveTowardsNextWaypoint(sq);
        } else {
            // 无航点：原地盘旋
            orbitHoldPoint(sq);
        }

        // 更新飞机编队位置
        updateFormation(sq);
    }

    /**
     * 朝下一个航点移动（借鉴RtsSquadron.moveTowardsNextWaypoint）
     */
    private static void moveTowardsNextWaypoint(Squadron sq) {
        Waypoint wp = sq.waypoints.get(0);
        double dx = wp.x - sq.x;
        double dz = wp.z - sq.z;
        double dist = Math.hypot(dx, dz);

        if (dist <= Squadron.CRUISE_SPEED || dist <= 2.0D) {
            // 到达航点
            sq.x = wp.x;
            sq.z = wp.z;
            sq.waypoints.remove(0);
            if (sq.waypoints.isEmpty()) {
                // 所有航点完成→无缝盘旋
                sq.beginOrbitFromCurrentPosition();
            }
            return;
        }

        // 向航点移动
        sq.x += dx / dist * Squadron.CRUISE_SPEED;
        sq.z += dz / dist * Squadron.CRUISE_SPEED;
    }

    /**
     * 原地盘旋（借鉴RtsSquadron.orbitHoldPoint）
     */
    private static void orbitHoldPoint(Squadron sq) {
        sq.orbitAngle += Math.max(0.006D, Squadron.CRUISE_SPEED / Squadron.ORBIT_RADIUS);
        sq.x = sq.holdX + Math.cos(sq.orbitAngle) * Squadron.ORBIT_RADIUS;
        sq.z = sq.holdZ + Math.sin(sq.orbitAngle) * Squadron.ORBIT_RADIUS;
    }

    // ── RETURNING ──

    private static void tickReturning(Squadron sq) {
        double dx = sq.runwayWorldPos.x - sq.x;
        double dz = sq.runwayWorldPos.z - sq.z;
        double dist = Math.hypot(dx, dz);

        if (dist <= 8.0D) {
            // 接近跑道→降落
            sq.state = Squadron.State.LANDING;
            sq.stateTicks = 0;
            return;
        }

        sq.x += dx / dist * Squadron.CRUISE_SPEED;
        sq.z += dz / dist * Squadron.CRUISE_SPEED;
        updateFormation(sq);
    }

    // ── LANDING ──

    private static void tickLanding(Squadron sq) {
        if (sq.stateTicks >= Squadron.LANDING_TICKS) {
            sq.state = Squadron.State.STANDBY;
            sq.stateTicks = 0;
            sq.x = sq.runwayWorldPos.x;
            sq.z = sq.runwayWorldPos.z;
            sq.holdX = sq.x;
            sq.holdZ = sq.z;
            sq.waypoints.clear();
            return;
        }

        double t = 1.0 - sq.stateTicks / Squadron.LANDING_TICKS;
        double runwayDirRad = Math.toRadians(sq.runwayFacing);
        Vec3 dir = new Vec3(Math.sin(runwayDirRad), 0, -Math.cos(runwayDirRad));

        sq.x = sq.runwayWorldPos.x + dir.x * t * 200;
        sq.z = sq.runwayWorldPos.z + dir.z * t * 200;

        for (SquadronPlane p : sq.planes) {
            p.position = new Vec3(sq.x, sq.runwayWorldPos.y, sq.z);
            p.visible = true;
            p.yaw = sq.runwayFacing;
        }
    }

    // ── 编队更新 ──

    private static void updateFormation(Squadron sq) {
        for (int i = 0; i < Squadron.PLANES_PER_SQUADRON; i++) {
            SquadronPlane p = sq.planes.get(i);
            p.visible = true;

            Vec3 formPos = getFormationPosition(sq, i);

            // 平滑移动到编队位置
            Vec3 toForm = formPos.subtract(p.position);
            if (toForm.lengthSqr() > 1.0) {
                p.position = p.position.add(toForm.scale(0.15));
            } else {
                p.position = formPos;
            }

            // 朝向中队前进方向
            double yaw = getSquadronYaw(sq);
            p.yaw = (float) lerpAngle(p.yaw, yaw, 0.08);
            p.pitch = 0;

            // 倾斜角（根据转向）
            double turnRate = getTurnRate(sq);
            double rollVal = turnRate * 15;
            if (rollVal > 30) rollVal = 30;
            if (rollVal < -30) rollVal = -30;
            p.roll = (float) rollVal;
        }

        sq.formationCenter = new Vec3(sq.x, sq.y, sq.z);
    }

    /**
     * 获取菱形编队位置
     */
    private static Vec3 getFormationPosition(Squadron sq, int planeIndex) {
        double yawRad = Math.toRadians(getSquadronYaw(sq));
        Vec3 forward = new Vec3(-Math.sin(yawRad), 0, Math.cos(yawRad)).normalize();
        Vec3 right = new Vec3(Math.cos(yawRad), 0, Math.sin(yawRad)).normalize();

        double[] off = FORMATION_OFFSETS[planeIndex % FORMATION_OFFSETS.length];
        return new Vec3(sq.x, sq.y, sq.z)
                .add(forward.scale(off[1] * Squadron.FORMATION_SPACING))
                .add(right.scale(off[0] * Squadron.FORMATION_SPACING));
    }

    private static double getSquadronYaw(Squadron sq) {
        if (!sq.waypoints.isEmpty()) {
            Waypoint wp = sq.waypoints.get(0);
            double dx = wp.x - sq.x;
            double dz = wp.z - sq.z;
            if (Math.hypot(dx, dz) > 0.1) {
                return Math.toDegrees(Math.atan2(-dx, dz));
            }
        }
        // 盘旋中：沿切线方向
        return Math.toDegrees(sq.orbitAngle + Math.PI * 0.5);
    }

    private static double getTurnRate(Squadron sq) {
        // 简单估算转向率
        if (!sq.waypoints.isEmpty()) {
            Waypoint wp = sq.waypoints.get(0);
            double dx = wp.x - sq.x;
            double dz = wp.z - sq.z;
            double targetYaw = Math.atan2(-dx, dz);
            double currentYaw = Math.toRadians(getSquadronYaw(sq));
            double diff = targetYaw - currentYaw;
            while (diff > Math.PI) diff -= 2 * Math.PI;
            while (diff < -Math.PI) diff += 2 * Math.PI;
            return diff;
        }
        return 0.006; // 盘旋自然转向
    }

    // ── 角度插值 ──

    private static double lerpAngle(double current, double target, double factor) {
        double diff = target - current;
        while (diff > 180) diff -= 360;
        while (diff < -180) diff += 360;
        return current + diff * factor;
    }

    // ── 命令接口 ──

    public static void commandTakeoff(Squadron sq) {
        if (sq.state != Squadron.State.STANDBY) return;
        sq.state = Squadron.State.TAKING_OFF;
        sq.stateTicks = 0;
    }

    public static void commandReturn(Squadron sq) {
        if (!sq.canReturn()) return;
        sq.state = Squadron.State.RETURNING;
        sq.stateTicks = 0;
        sq.waypoints.clear();
    }

    public static void commandMove(Squadron sq, Vec3 target) {
        if (sq.state != Squadron.State.CRUISING) return;
        sq.waypoints.clear();
        sq.addWaypoint(new Waypoint(target.x, sq.y, target.z));
    }

    public static void commandAddWaypoint(Squadron sq, Vec3 target) {
        if (sq.state != Squadron.State.CRUISING) return;
        sq.addWaypoint(new Waypoint(target.x, sq.y, target.z));
    }
}
