package com.yourname.radaraddon.firecontrol;

import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * JDAM / 滑翔弹投放窗口（CCRP）。不用舰载 {@code FireControlSolver}。
 * 速度按 VS 世界系 blocks/s；高度带与篮门限是玩法门限，不是精确弹道。
 */
public final class BombReleaseSolver {

    public static final float GLIDE_RATIO = 8.0f;
    /**
     * 白圈：相对目标高度的命中包线。
     * 箭矢每 tick 重力 0.05，旧 5:1 指令实际约 2.6:1 提前接地。
     */
    public static final float GPS_GLIDE_RATIO = 2.8f;
    public static final float MIN_ALT = 40.0f;
    public static final float MAX_ALT = 420.0f;
    public static final float HDG_GATE = 12.0f;
    public static final float RING_HDG_GATE = 40.0f;
    public static final float RING_ROLL_GATE = 40.0f;
    public static final float RING_PITCH_HI = 15.0f;
    public static final float RING_PITCH_LO = -40.0f;
    public static final float AGM_HDG_GATE = 50.0f;
    public static final float AGM_ROLL_GATE = 50.0f;
    public static final float AGM_PITCH_HI = 25.0f;
    public static final float AGM_PITCH_LO = -50.0f;
    public static final float AGM_MIN_RANGE = 40.0f;
    public static final float ALT_GATE = 40.0f;
    public static final float PITCH_LO = -15.0f;
    public static final float PITCH_HI = -8.0f;
    public static final float ROLL_GATE = 25.0f;
    private static final double G = 20.0;
    private static final float UNGUIDED_SAG = 5.0f;

    private BombReleaseSolver() {}

    public static BombReleaseOwnState captureOwn(Object ship, Vec3 fallbackPos, Vec3 fallbackVel, float fallbackHdg) {
        Vec3 pos = fallbackPos != null ? fallbackPos : Vec3.ZERO;
        Vec3 vel = fallbackVel != null ? fallbackVel : Vec3.ZERO;
        float hdg = fallbackHdg;
        float pitch = 0f;
        float roll = 0f;
        if (ship != null) {
            Vec3 sp = VS2ReflectionHelper.getShipPos(ship);
            if (sp != null) pos = sp;
            Vec3 sv = VS2ReflectionHelper.getShipVelocity(ship);
            if (sv != null) vel = sv;
            double yaw = VS2ReflectionHelper.getShipYawRadians(ship);
            if (!Double.isNaN(yaw)) {
                hdg = wrap360((float) Math.toDegrees(yaw) + 180f);
            }
            Vec3 fwd = VS2ReflectionHelper.transformDirectionToWorld(ship, 0, 0, 1);
            if (fwd != null && fwd.lengthSqr() > 1e-8) {
                Vec3 n = fwd.normalize();
                pitch = (float) Math.toDegrees(Math.asin(Mth.clamp(n.y, -1.0, 1.0)));
            }
            Vec3 right = VS2ReflectionHelper.transformDirectionToWorld(ship, 1, 0, 0);
            if (right != null && right.lengthSqr() > 1e-8) {
                Vec3 n = right.normalize();
                roll = (float) Math.toDegrees(Math.atan2(n.y, Math.hypot(n.x, n.z)));
            }
        }
        float alt = (float) pos.y;
        return new BombReleaseOwnState(pos, vel, hdg, pitch, roll, alt);
    }

    public static BombReleaseResult solve(BombReleaseOwnState own, Vec3 tgtPos, @Nullable Vec3 tgtVel) {
        if (own == null || tgtPos == null) return BombReleaseResult.empty();
        Vec3 aim = tgtPos;
        if (tgtVel != null && tgtVel.lengthSqr() > 1e-6) {
            double lead = 2.0;
            aim = tgtPos.add(tgtVel.scale(lead));
        }
        double dx = aim.x - own.pos.x;
        double dz = aim.z - own.pos.z;
        float range = (float) Math.hypot(dx, dz);
        float desiredHdg = wrap360((float) Math.toDegrees(Math.atan2(-dx, dz)) + 180f);
        float hdgErr = wrap180(desiredHdg - own.headingDeg);
        float desiredAlt = Mth.clamp(range / GLIDE_RATIO, MIN_ALT, MAX_ALT);
        float altNow = own.altAgl;
        float altErr = desiredAlt - altNow;
        float vg = (float) Math.hypot(own.vel.x, own.vel.z);
        if (vg < 8f) vg = 8f;
        float fallT = (float) Math.sqrt(Math.max(2.0, 2.0 * Math.max(8.0, altNow) / G));
        float releaseRange = vg * fallT * 1.15f;
        float tRel = (range - releaseRange) / vg;
        boolean hdgOk = Math.abs(hdgErr) <= HDG_GATE;
        boolean altOk = Math.abs(altErr) <= ALT_GATE;
        boolean pitchOk = own.pitchDeg >= PITCH_LO - 4f && own.pitchDeg <= PITCH_HI + 6f;
        boolean rollOk = Math.abs(own.rollDeg) <= ROLL_GATE;
        boolean rangeOk = tRel >= -1.2f && tRel <= 8.0f && range > 12f;
        boolean inBasket = hdgOk && altOk && pitchOk && rollOk && rangeOk;

        String turn = Math.abs(hdgErr) < 1.5f ? "正对" : (hdgErr > 0 ? "右偏 " + Math.round(hdgErr) + "°" : "左偏 " + Math.round(-hdgErr) + "°");
        String climb = Math.abs(altErr) < 8f ? "高度好" : (altErr > 0 ? "爬" : "降");
        String rel = inBasket ? "RELEASE" : (tRel > 0 ? String.format("%.0fs TO REL", tRel) : "UNSAFE");
        String cue = String.format("HDG %03.0f  %s  |  ALT %.0f  现 %.0f  %s  |  PITCH %.0f~%.0f  |  %s",
                (double) desiredHdg, turn, (double) desiredAlt, (double) altNow, climb,
                (double) PITCH_LO, (double) PITCH_HI, rel);
        return new BombReleaseResult(desiredAlt, desiredHdg, PITCH_LO, PITCH_HI, tRel, inBasket, cue, hdgErr, altErr, altNow, range);
    }

    /** 相对该目标的投放高度（不是世界 Y）。 */
    public static float heightAboveTarget(BombReleaseOwnState own, @Nullable Vec3 tgt) {
        if (own == null) return 0f;
        double ty = tgt != null ? tgt.y : own.pos.y - MIN_ALT;
        return (float) Math.max(8.0, own.pos.y - ty);
    }

    /** 当前高度下 JDAM 最远投放距离（圈外沿=姿态正确时能命中）。 */
    public static float maxReleaseRange(BombReleaseOwnState own) {
        return maxReleaseRange(own, null);
    }

    public static float maxReleaseRange(BombReleaseOwnState own, @Nullable Vec3 tgt) {
        if (own == null) return 0f;
        float h = heightAboveTarget(own, tgt);
        float hEff = Math.max(8f, h - UNGUIDED_SAG);
        return Math.max(24f, hEff * GPS_GLIDE_RATIO) * 0.90f;
    }

    /**
     * 白圈内且姿态安全才自动投：机头朝向目标、坡度不大、不要倒飞。
     * 高度只用「比目标高 8 格」，不用 CCRP 的 40 格门限。
     */
    public static boolean inReleaseRing(BombReleaseOwnState own, Vec3 tgt, float ringR) {
        if (own == null || tgt == null || ringR <= 1f) return false;
        if ((own.pos.y - tgt.y) < 8.0) return false;
        if (!attitudeSafe(own, tgt)) return false;
        double dx = tgt.x - own.pos.x;
        double dz = tgt.z - own.pos.z;
        double horiz = Math.hypot(dx, dz);
        float vgBt = own.vel != null ? (float) (Math.hypot(own.vel.x, own.vel.z) / 20.0) : 0.4f;
        float minR = Math.max(16f, 12f * Math.max(0.35f, vgBt) + 8f);
        if (horiz < minR) return false;
        return horiz <= ringR + 2.0;
    }

    /** JDAM 滑翔圈、AGM 2000、ARM 4000。 */
    public static float envelopeRange(BombReleaseOwnState own, @Nullable Vec3 tgt, byte kind) {
        if (com.yourname.radaraddon.LaserPodRackScan.isArmKind(kind)) return CombatRangeConfig.ARM_LOCK;
        if (com.yourname.radaraddon.LaserPodRackScan.isAgmKind(kind)
                || com.yourname.radaraddon.LaserPodRackScan.isOpticalMitlKind(kind)) return CombatRangeConfig.AGM_LOCK;
        return maxReleaseRange(own, tgt);
    }

    public static boolean inEnvelope(BombReleaseOwnState own, Vec3 tgt, float ringR, byte kind) {
        if (com.yourname.radaraddon.LaserPodRackScan.isArmKind(kind)
                || com.yourname.radaraddon.LaserPodRackScan.isAgmKind(kind)
                || com.yourname.radaraddon.LaserPodRackScan.isOpticalMitlKind(kind)) {
            return inAgmRange(own, tgt, ringR);
        }
        return inReleaseRing(own, tgt, ringR);
    }

    /**
     * AGM：进射程且机头大致朝目标即可发射。不要求比目标高 8 格。
     */
    public static boolean inAgmRange(BombReleaseOwnState own, Vec3 tgt, float ringR) {
        if (own == null || tgt == null || ringR <= 1f) return false;
        if (!agmAttitudeOk(own, tgt)) return false;
        double dx = tgt.x - own.pos.x;
        double dz = tgt.z - own.pos.z;
        double horiz = Math.hypot(dx, dz);
        if (horiz < AGM_MIN_RANGE) return false;
        return horiz <= ringR + 8.0;
    }

    public static boolean agmAttitudeOk(BombReleaseOwnState own, Vec3 tgt) {
        if (own == null || tgt == null) return false;
        if (Math.abs(own.rollDeg) > AGM_ROLL_GATE) return false;
        if (own.pitchDeg > AGM_PITCH_HI || own.pitchDeg < AGM_PITCH_LO) return false;
        double dx = tgt.x - own.pos.x;
        double dz = tgt.z - own.pos.z;
        if (Math.hypot(dx, dz) < 1.0) return false;
        float brg = wrap360((float) Math.toDegrees(Math.atan2(-dx, dz)) + 180f);
        float hdg = own.headingDeg;
        if (own.vel != null && Math.hypot(own.vel.x, own.vel.z) > 8.0) {
            hdg = wrap360((float) Math.toDegrees(Math.atan2(-own.vel.x, own.vel.z)) + 180f);
        }
        return Math.abs(wrap180(brg - hdg)) <= AGM_HDG_GATE;
    }

    public static boolean attitudeSafe(BombReleaseOwnState own, Vec3 tgt) {
        if (own == null || tgt == null) return false;
        if (Math.abs(own.rollDeg) > RING_ROLL_GATE) return false;
        if (own.pitchDeg > RING_PITCH_HI || own.pitchDeg < RING_PITCH_LO) return false;
        double dx = tgt.x - own.pos.x;
        double dz = tgt.z - own.pos.z;
        if (Math.hypot(dx, dz) < 1.0) return false;
        float brg = wrap360((float) Math.toDegrees(Math.atan2(-dx, dz)) + 180f);
        float hdg = own.headingDeg;
        if (own.vel != null && Math.hypot(own.vel.x, own.vel.z) > 8.0) {
            hdg = wrap360((float) Math.toDegrees(Math.atan2(-own.vel.x, own.vel.z)) + 180f);
        }
        return Math.abs(wrap180(brg - hdg)) <= RING_HDG_GATE;
    }

    public static BombReleaseResult withBasket(BombReleaseResult r, boolean inBasket, String cuePrefix) {
        if (r == null) return BombReleaseResult.empty();
        String cue = cuePrefix == null || cuePrefix.isEmpty() ? r.cue : cuePrefix + r.cue;
        return new BombReleaseResult(r.desiredAlt, r.desiredHdg, r.pitchLo, r.pitchHi, r.tRelSec, inBasket, cue,
                r.hdgErr, r.altErr, r.altNow, r.rangeHoriz);
    }

    public static String pilotShort(BombReleaseResult r) {
        if (r == null || r.cue.isEmpty()) return "";
        String turn = Math.abs(r.hdgErr) < 1.5f ? "正对" : (r.hdgErr > 0 ? "右 " + Math.round(r.hdgErr) + "°" : "左 " + Math.round(-r.hdgErr) + "°");
        String vert = Math.abs(r.altErr) < 8f ? "WINGS LVL" : (r.altErr > 0 ? "CLIMB" : "DESC");
        String rel = r.inBasket ? "RELEASE" : (r.tRelSec > 0 ? String.format("%.0fs", r.tRelSec) : "UNSAFE");
        return String.format("HDG %03.0f %s  ALT %.0f/%.0f %s  %s",
                (double) r.desiredHdg, turn, (double) r.altNow, (double) r.desiredAlt, vert, rel);
    }

    private static float wrap360(float a) {
        a %= 360f;
        if (a < 0) a += 360f;
        return a;
    }

    private static float wrap180(float a) {
        a %= 360f;
        if (a > 180f) a -= 360f;
        if (a < -180f) a += 360f;
        return a;
    }
}
