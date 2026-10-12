package com.yourname.radaraddon.ship;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 飞艇中央力总线：同船螺旋桨只上报能力，车钟/舵机/高度写指令；
 * 每 tick 末向 VS 打<strong>一个</strong>合力 + <strong>一个</strong>合力矩。
 */
public final class AirshipForceBus {

    public static final double ALT_MIN = -64.0;
    public static final double ALT_MAX = 320.0;
    public static final float BOOST_MULT = 1.35f;
    public static final double ENGAGE_ALT_OFFSET = 24.0;

    public static final class Snapshot {
        public final long shipId;
        public final float power;
        public final float thrustCmd;
        public final float pivotCmd;
        public final float liftKN;
        public final float thrustKN;
        public final int rotors;
        public final float targetAlt;
        public final float currentAlt;
        public final boolean altAuto;
        public final float altForceKN;
        public final float collective;
        public final int autoRotors;
        public final float liftMargin;
        public final float eccentricity;
        public final float stressSU;
        public final boolean stabilize;
        public final boolean boost;
        public final float integrityAvg;
        public final long expireMs;

        public Snapshot(long shipId, float power, float thrustCmd, float pivotCmd,
                        float liftKN, float thrustKN, int rotors,
                        float targetAlt, float currentAlt, boolean altAuto, float altForceKN,
                        float collective, int autoRotors,
                        float liftMargin, float eccentricity, float stressSU,
                        boolean stabilize, boolean boost, float integrityAvg,
                        long expireMs) {
            this.shipId = shipId;
            this.power = power;
            this.thrustCmd = thrustCmd;
            this.pivotCmd = pivotCmd;
            this.liftKN = liftKN;
            this.thrustKN = thrustKN;
            this.rotors = rotors;
            this.targetAlt = targetAlt;
            this.currentAlt = currentAlt;
            this.altAuto = altAuto;
            this.altForceKN = altForceKN;
            this.collective = collective;
            this.autoRotors = autoRotors;
            this.liftMargin = liftMargin;
            this.eccentricity = eccentricity;
            this.stressSU = stressSU;
            this.stabilize = stabilize;
            this.boost = boost;
            this.integrityAvg = integrityAvg;
            this.expireMs = expireMs;
        }

        public boolean alive() {
            return System.currentTimeMillis() < expireMs;
        }
    }

    private static final class Cmd {
        double thrust;
        double pivot;
        double pitch;
        double roll;
        long expireNanos;
        @Nullable Object ship;
    }

    /** Clockwork 风格：把船「上」对准 targetUp（世界系），带角速度阻尼。 */
    private static final class GyroTarget {
        boolean active;
        /** 当前追跟中的目标 up（给 TAOV mixin / 力矩用） */
        double tx = 0, ty = 1, tz = 0;
        /** 摇杆瞬时期望 up */
        double dx = 0, dy = 1, dz = 0;
        long expireNanos;
        long lastSlewNanos;
        @Nullable Object ship;
    }

    /** 航向保持：缓对准目标航向（同定高思路）。 */
    private static final class HeadingHold {
        boolean enabled;
        double targetDeg;
        @Nullable Object ship;
    }

    private static final class AltHold {
        boolean enabled;
        double targetY = 80.0;
        double currentY = 80.0;
        double holdBias;
        double lastForce;
        double lastVelY;
        int controlTick;
        @Nullable Object ship;
    }

    private static final class Acc {
        Object ship;
        Object applier;
        double mass = 50_000.0;

        double liftFx, liftFy, liftFz, liftCap;
        double thrustCap;
        double yawCap;
        double dampFx, dampFy, dampFz;
        double dampTx, dampTy, dampTz;
        double stabTx, stabTy, stabTz;
        double leverTx, leverTy, leverTz;
        double gasbagLift;
        double ballastDown;
        double liftMomentX, liftMomentZ, liftWeight;
        float powerSum;
        int powerSamples;
        int rotorCount;
        int autoRotorCount;
        float stressDemand;
        float integritySum;
        int integritySamples;
        boolean overstressed;
    }

    private static final class Flags {
        boolean stabilize = true;
        boolean boost;
        long boostUntilNanos;
        @Nullable Object ship;
    }

    private static final ConcurrentHashMap<Long, Acc> ACC = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Cmd> CMD = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, AltHold> ALT = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, GyroTarget> GYRO = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, HeadingHold> HEADING = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Float> COLLECTIVE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Float> MANUAL_COLLECTIVE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Flags> FLAGS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Snapshot> CLIENT = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Integer> LAST_BROADCAST = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> ACTIVE_ROTORS_UNTIL = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Float> STRESS_DEMAND = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Vec3> RECOIL = new ConcurrentHashMap<>();

    private static final long CMD_TTL_NANOS = 2_000_000_000L;
    private static final long LATCH_EXPIRE = Long.MAX_VALUE / 4;
    private static final long ACTIVE_ROTOR_HOLD_NANOS = 3_000_000_000L;
    private static final float LIMP_POWER = 0.15f;
    private static final float HOVER_COLLECTIVE = 0.55f;
    private static final double GRAVITY = 10.0;
    private static final double HOVER_MARGIN = 1.20;
    private static final double THRUST_MARGIN = 0.40;
    private static final int ALT_CONTROL_INTERVAL = 4;
    private static final double ALT_DT = ALT_CONTROL_INTERVAL / 20.0;
    private static final double ARRIVE_ERR = 1.2;
    private static final double HOLD_LOCK_ERR = 0.25;
    private static final double HOLD_LOCK_VEL = 0.05;
    private static int flushSerial;

    private AirshipForceBus() {}

    private static Acc acc(long shipId) {
        return ACC.computeIfAbsent(shipId, id -> new Acc());
    }

    private static Cmd cmd(long shipId) {
        return CMD.computeIfAbsent(shipId, id -> new Cmd());
    }

    private static AltHold alt(long shipId) {
        return ALT.computeIfAbsent(shipId, id -> new AltHold());
    }

    private static GyroTarget gyro(long shipId) {
        return GYRO.computeIfAbsent(shipId, id -> new GyroTarget());
    }

    public record GyroTargetView(boolean active, double x, double y, double z) {}

    @Nullable
    public static GyroTargetView peekGyroTarget(long shipId) {
        if (shipId <= 0L) return null;
        GyroTarget g = GYRO.get(shipId);
        if (g == null || !g.active || System.nanoTime() > g.expireNanos) return null;
        return new GyroTargetView(true, g.tx, g.ty, g.tz);
    }

    public static boolean hasActiveGyro(long shipId) {
        return peekGyroTarget(shipId) != null;
    }

    private static boolean hasTaovHelmInducer(Object ship) {
        if (ship == null) return false;
        try {
            Class<?> clz = Class.forName("com.verr1.taov.foundation.vs.attachments.PlayerHelmForceInducer");
            java.lang.reflect.Method m = ship.getClass().getMethod("getAttachment", Class.class);
            return m.invoke(ship, clz) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Flags flags(long shipId) {
        return FLAGS.computeIfAbsent(shipId, id -> new Flags());
    }

    /** 同舰近期有旋翼贡献 → 桥楼只写总线，不写 TAOV Helm */
    public static boolean hasActiveRotors(long shipId) {
        if (shipId <= 0L) return false;
        Long until = ACTIVE_ROTORS_UNTIL.get(shipId);
        return until != null && System.nanoTime() < until;
    }

    public static void setThrust(long shipId, @Nullable Object ship, double thrust) {
        if (shipId <= 0L) return;
        Cmd c = cmd(shipId);
        if (ship != null) c.ship = ship;
        c.thrust = Mth.clamp((float) thrust, -1f, 1f);
        refreshCmdExpire(c);
    }

    public static void setPivot(long shipId, @Nullable Object ship, double pivot) {
        if (shipId <= 0L) return;
        Cmd c = cmd(shipId);
        if (ship != null) c.ship = ship;
        c.pivot = Mth.clamp((float) pivot, -1f, 1f);
        refreshCmdExpire(c);
    }

    public static void setPitch(long shipId, @Nullable Object ship, double pitch) {
        if (shipId <= 0L) return;
        Cmd c = cmd(shipId);
        if (ship != null) c.ship = ship;
        c.pitch = Mth.clamp((float) pitch, -1f, 1f);
        refreshCmdExpire(c);
    }

    public static void setRoll(long shipId, @Nullable Object ship, double roll) {
        if (shipId <= 0L) return;
        Cmd c = cmd(shipId);
        if (ship != null) c.ship = ship;
        c.roll = Mth.clamp((float) roll, -1f, 1f);
        refreshCmdExpire(c);
    }

    /**
     * 仪表点击：点在哪 = 目标姿态（满半径 ±45°），再缓慢对齐到该姿态。
     * pitchStick + = 仰头；rollStick + = 右滚。
     */
    public static void setAttitudeFromStick(long shipId, @Nullable Object ship,
                                            double pitchStick, double rollStick) {
        if (shipId <= 0L) return;
        Cmd c = cmd(shipId);
        if (ship != null) c.ship = ship;
        // 线性映射：UI 点到哪就是目标，不再压缩灵敏度
        c.pitch = Mth.clamp((float) pitchStick, -1f, 1f);
        c.roll = Mth.clamp((float) rollStick, -1f, 1f);
        refreshCmdExpire(c);
        setStabilize(shipId, ship, true);

        Object s = ship != null ? ship : c.ship;
        double p = c.pitch * ATT_MAX_RAD;
        double r = c.roll * ATT_MAX_RAD;
        Vec3 desired;
        if (s != null) {
            Vec3 forward = shipForwardWorld(s);
            Vec3 right = shipRightWorld(s);
            desired = new Vec3(0, 1, 0);
            // +滚：右翼下；+俯仰：机头上（绕右轴取负，与 VS 前向 -Z 一致）
            desired = rotateAround(desired, forward, r);
            desired = rotateAround(desired, right, -p);
        } else {
            double cy = Math.cos(p), sy = Math.sin(p);
            double cr = Math.cos(r), sr = Math.sin(r);
            desired = new Vec3(sr * cy, cy * cr, sy);
        }
        if (desired.lengthSqr() < 1e-8) desired = new Vec3(0, 1, 0);
        else desired = desired.normalize();

        GyroTarget g = gyro(shipId);
        if (ship != null) g.ship = ship;
        boolean want = Math.abs(c.pitch) > 0.02 || Math.abs(c.roll) > 0.02;
        if (want && !g.active && s != null) {
            Vec3 cur = shipUpWorld(s);
            g.tx = cur.x;
            g.ty = cur.y;
            g.tz = cur.z;
            g.lastSlewNanos = 0L;
        }
        g.active = want;
        g.dx = desired.x;
        g.dy = desired.y;
        g.dz = desired.z;
        if (!want) {
            g.dx = 0;
            g.dy = 1;
            g.dz = 0;
        }
        g.expireNanos = g.active ? LATCH_EXPIRE : System.nanoTime() + CMD_TTL_NANOS;
        slewGyroTowardDesired(g);
        maybeLogGyro(shipId, s, c, g);
    }

    /** 满半径目标 ±45°；对齐速度约 10°/秒（按真实时间，与定高慢慢对准同类）。 */
    private static final double ATT_MAX_RAD = Math.toRadians(45.0);
    private static final double GYRO_SLEW_DEG_PER_SEC = 10.0;

    private static volatile boolean HELM_DIAG = false;
    private static final ConcurrentHashMap<Long, Long> LAST_GYRO_LOG = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> LAST_HDG_LOG = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> LAST_DRIFT_LOG = new ConcurrentHashMap<>();

    public static boolean helmDiagEnabled() {
        return HELM_DIAG;
    }

    public static void setHelmDiag(boolean on) {
        HELM_DIAG = on;
    }

    /** 把当前目标 up 朝期望 up 按时间缓慢转动。 */
    private static void slewGyroTowardDesired(GyroTarget g) {
        long now = System.nanoTime();
        double dt = g.lastSlewNanos <= 0L ? (1.0 / 60.0)
                : Math.min(0.05, (now - g.lastSlewNanos) * 1e-9);
        g.lastSlewNanos = now;
        double maxStep = Math.toRadians(GYRO_SLEW_DEG_PER_SEC * dt);

        Vec3 cur = new Vec3(g.tx, g.ty, g.tz);
        Vec3 des = new Vec3(g.dx, g.dy, g.dz);
        if (cur.lengthSqr() < 1e-8) cur = new Vec3(0, 1, 0);
        else cur = cur.normalize();
        if (des.lengthSqr() < 1e-8) des = new Vec3(0, 1, 0);
        else des = des.normalize();
        double dot = Mth.clamp(cur.dot(des), -1.0, 1.0);
        double ang = Math.acos(dot);
        if (ang < 1e-4 || maxStep <= 0) {
            g.tx = des.x;
            g.ty = des.y;
            g.tz = des.z;
            return;
        }
        double step = Math.min(1.0, maxStep / ang);
        Vec3 next = cur.scale(1.0 - step).add(des.scale(step));
        if (next.lengthSqr() < 1e-8) next = des;
        else next = next.normalize();
        g.tx = next.x;
        g.ty = next.y;
        g.tz = next.z;
    }

    private static void maybeLogGyro(long shipId, @Nullable Object ship, Cmd c, GyroTarget g) {
        if (!HELM_DIAG) return;
        long now = System.nanoTime();
        Long last = LAST_GYRO_LOG.get(shipId);
        if (last != null && now - last < 1_000_000_000L) return;
        LAST_GYRO_LOG.put(shipId, now);
        float[] att = peekAttitudeDeg(ship);
        double errUp = 0;
        if (g != null && g.active) {
            Vec3 cur = ship != null ? shipUpWorld(ship) : new Vec3(0, 1, 0);
            Vec3 des = new Vec3(g.dx, g.dy, g.dz).normalize();
            Vec3 slewed = new Vec3(g.tx, g.ty, g.tz).normalize();
            errUp = Math.toDegrees(Math.acos(Mth.clamp(cur.normalize().dot(des), -1.0, 1.0)));
            double errSlew = Math.toDegrees(Math.acos(Mth.clamp(slewed.dot(des), -1.0, 1.0)));
            RadarAddonMod.LOGGER.info(
                    "[HelmGyro] ship={} stickP={}/ stickR={}/ curP={}/ curR={}/ tgtStick≈±45° errUp={}/° slewLeft={}/° active={}",
                    shipId,
                    String.format("%.2f", c.pitch), String.format("%.2f", c.roll),
                    String.format("%.1f", att[0]), String.format("%.1f", att[1]),
                    String.format("%.1f", errUp), String.format("%.1f", errSlew),
                    g.active);
        }
    }

    private static Vec3 rotateAround(Vec3 v, Vec3 axis, double angle) {
        if (Math.abs(angle) < 1e-8 || axis.lengthSqr() < 1e-12) return v;
        Vec3 k = axis.normalize();
        double cos = Math.cos(angle), sin = Math.sin(angle);
        Vec3 cross = k.cross(v);
        double dot = k.dot(v);
        return v.scale(cos).add(cross.scale(sin)).add(k.scale(dot * (1.0 - cos)));
    }

    public static void clearAttitude(long shipId) {
        GYRO.remove(shipId);
        Cmd c = CMD.get(shipId);
        if (c != null) {
            c.pitch = 0;
            c.roll = 0;
            refreshCmdExpire(c);
        }
    }

    /** 设定目标航向（度 0..360），缓对准；pivot 会写入总线并由驾驶台同步 TAOV 舵。 */
    public static void setHeadingTarget(long shipId, @Nullable Object ship, double headingDeg) {
        if (shipId <= 0L) return;
        HeadingHold h = HEADING.computeIfAbsent(shipId, id -> new HeadingHold());
        if (ship != null) h.ship = ship;
        h.enabled = true;
        h.targetDeg = ((headingDeg % 360.0) + 360.0) % 360.0;
    }

    public static void clearHeadingHold(long shipId) {
        HEADING.remove(shipId);
        // 不把 pivot 清零：舵机/驾驶台滑条要能立刻接管，避免被航向保持踩死
    }

    public static boolean hasHeadingHold(long shipId) {
        HeadingHold h = HEADING.get(shipId);
        return h != null && h.enabled;
    }

    public static double peekHeadingTarget(long shipId) {
        HeadingHold h = HEADING.get(shipId);
        return h != null && h.enabled ? h.targetDeg : Double.NaN;
    }

    /**
     * 每 tick：按航向误差算舵角（接近目标减速），写入 Cmd.pivot。
     * 对准后结束保持并返回 NaN（不再每 tick 写 0 踩死舵机）。
     * <p>
     * 符号：指南针误差 &gt;0 需右转（航向增大）；TAOV/舵机约定右舵 = 负 pivot
     * （见 {@code SteeringGearBlockEntity}），故 pivot = −err 增益。再加 ωy 阻尼防左右摆。
     * @return TAOV pivot −1..1；无保持/已对准则 NaN
     */
    public static double tickHeadingHold(long shipId, @Nullable Object ship) {
        HeadingHold h = HEADING.get(shipId);
        if (h == null || !h.enabled) return Double.NaN;
        if (ship != null) h.ship = ship;
        Object s = h.ship != null ? h.ship : ship;
        if (s == null) s = resolveShip(shipId);
        if (s == null) return Double.NaN;

        float[] att = peekAttitudeDeg(s);
        double cur = att[2];
        double err = wrapDeg180(h.targetDeg - cur);
        double yawRateDeg = Math.toDegrees(VS2ReflectionHelper.getShipOmega(s).y);
        // 到位且角速度很小才松手，避免带着残余转速冲过目标
        if (Math.abs(err) < 2.5 && Math.abs(yawRateDeg) < 4.0) {
            if (HELM_DIAG) {
                RadarAddonMod.LOGGER.info("[HelmHdg] ship={} aligned cur={}/ tgt={}/ → clear hold",
                        shipId, String.format("%.1f", cur), String.format("%.1f", h.targetDeg));
            }
            HEADING.remove(shipId);
            Cmd done = CMD.get(shipId);
            if (done != null) {
                done.pivot = 0;
            }
            return 0.0;
        }
        // 右转为负 pivot；满舵约 90° 误差；近目标再收
        double pivot = -Mth.clamp(err / 90.0, -1.0, 1.0);
        if (Math.abs(err) < 50.0) {
            pivot *= Math.abs(err) / 50.0;
        }
        // 角速度阻尼（°/s）：正 ωy（右手系绕上）≈左转，需正 pivot 抵消
        pivot -= Mth.clamp(yawRateDeg / 45.0, -0.55, 0.55);
        pivot = Mth.clamp(pivot, -0.75, 0.75);
        Cmd c = cmd(shipId);
        c.ship = s;
        c.pivot = pivot;
        refreshCmdExpire(c);

        if (HELM_DIAG) {
            long now = System.nanoTime();
            Long last = LAST_HDG_LOG.get(shipId);
            if (last == null || now - last > 1_000_000_000L) {
                LAST_HDG_LOG.put(shipId, now);
                RadarAddonMod.LOGGER.info(
                        "[HelmHdg] ship={} cur={}/ tgt={}/ err={}/ yawR={}/ pivot={}/",
                        shipId,
                        String.format("%.1f", cur), String.format("%.1f", h.targetDeg),
                        String.format("%.1f", err), String.format("%.1f", yawRateDeg),
                        String.format("%.2f", pivot));
            }
        }
        return pivot;
    }

    private static double wrapDeg180(double d) {
        d = d % 360.0;
        if (d > 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    private static void refreshCmdExpire(Cmd c) {
        if (Math.abs(c.thrust) > 0.02 || Math.abs(c.pivot) > 0.02
                || Math.abs(c.pitch) > 0.02 || Math.abs(c.roll) > 0.02) {
            c.expireNanos = LATCH_EXPIRE;
        } else {
            c.expireNanos = System.nanoTime() + CMD_TTL_NANOS;
        }
    }

    public static void setAltitudeTarget(long shipId, @Nullable Object ship, double y) {
        if (shipId <= 0L) return;
        AltHold h = alt(shipId);
        if (ship != null) h.ship = ship;
        h.targetY = Mth.clamp((float) y, (float) ALT_MIN, (float) ALT_MAX);
    }

    public static void adjustAltitude(long shipId, @Nullable Object ship, double delta) {
        AltHold h = alt(shipId);
        setAltitudeTarget(shipId, ship, h.targetY + delta);
    }

    public static void setAltitudeAuto(long shipId, @Nullable Object ship, boolean enabled) {
        if (shipId <= 0L) return;
        AltHold h = alt(shipId);
        if (ship != null) h.ship = ship;
        h.enabled = enabled;
        if (!enabled) {
            h.lastForce = 0;
            h.holdBias = 0;
        }
    }

    public static void toggleAltitudeAuto(long shipId, @Nullable Object ship) {
        AltHold h = alt(shipId);
        setAltitudeAuto(shipId, ship, !h.enabled);
    }

    public static void holdAltitudeHere(long shipId, @Nullable Object ship) {
        if (shipId <= 0L) return;
        AltHold h = alt(shipId);
        if (ship != null) h.ship = ship;
        Object s = ship != null ? ship : h.ship;
        if (s != null) {
            double y = VSCompat.getShipCenterY(s);
            if (Double.isFinite(y)) h.currentY = y;
        }
        h.targetY = h.currentY;
        h.enabled = true;
    }

    /** 爬升到相对当前高度的射击优势高度并开 AUTO */
    public static void engageAltitudeAdvantage(long shipId, @Nullable Object ship, double offset) {
        if (shipId <= 0L) return;
        AltHold h = alt(shipId);
        if (ship != null) h.ship = ship;
        Object s = ship != null ? ship : h.ship;
        if (s != null) {
            double y = VSCompat.getShipCenterY(s);
            if (Double.isFinite(y)) h.currentY = y;
        }
        setAltitudeTarget(shipId, ship, h.currentY + offset);
        setAltitudeAuto(shipId, ship, true);
    }

    /** 手动总距 0..1；优先于高度 AUTO 代管 */
    public static void setManualCollective(long shipId, float collective) {
        if (shipId <= 0L) return;
        MANUAL_COLLECTIVE.put(shipId, Mth.clamp(collective, 0f, 1f));
    }

    public static void clearManualCollective(long shipId) {
        if (shipId <= 0L) return;
        MANUAL_COLLECTIVE.remove(shipId);
    }

    public static boolean hasManualCollective(long shipId) {
        return shipId > 0L && MANUAL_COLLECTIVE.containsKey(shipId);
    }

    public static void setStabilize(long shipId, @Nullable Object ship, boolean on) {
        if (shipId <= 0L) return;
        Flags f = flags(shipId);
        if (ship != null) f.ship = ship;
        f.stabilize = on;
    }

    public static void toggleStabilize(long shipId, @Nullable Object ship) {
        Flags f = flags(shipId);
        setStabilize(shipId, ship, !f.stabilize);
    }

    public static boolean isStabilize(long shipId) {
        Flags f = FLAGS.get(shipId);
        return f == null || f.stabilize;
    }

    /** 短时加力（约 4s） */
    public static void setBoost(long shipId, @Nullable Object ship, boolean on) {
        if (shipId <= 0L) return;
        Flags f = flags(shipId);
        if (ship != null) f.ship = ship;
        f.boost = on;
        f.boostUntilNanos = on ? System.nanoTime() + 4_000_000_000L : 0L;
    }

    public static void toggleBoost(long shipId, @Nullable Object ship) {
        Flags f = flags(shipId);
        boolean on = !(f.boost && System.nanoTime() < f.boostUntilNanos);
        setBoost(shipId, ship, on);
    }

    public static void applyRecoil(long shipId, @Nullable Object ship, Vec3 torqueImpulse) {
        if (shipId <= 0L || torqueImpulse == null) return;
        if (ship != null) flags(shipId).ship = ship;
        RECOIL.merge(shipId, torqueImpulse, Vec3::add);
    }

    public static void reportPower(long shipId, @Nullable Object ship, float factor) {
        if (shipId <= 0L || !(factor > 0f)) return;
        Acc a = acc(shipId);
        if (ship != null) a.ship = ship;
        a.powerSum += Mth.clamp(factor, 0f, 1f);
        a.powerSamples++;
    }

    public static void reportOverstressed(long shipId, boolean over) {
        if (shipId <= 0L || !over) return;
        acc(shipId).overstressed = true;
    }

    public static void reportStressDemand(long shipId, float su) {
        if (shipId <= 0L || su <= 0f) return;
        Acc a = acc(shipId);
        a.stressDemand += su;
    }

    public static float peekStressDemand(long shipId) {
        Float v = STRESS_DEMAND.get(shipId);
        return v == null ? 8f : v;
    }

    public static void contributeGasbag(long shipId, @Nullable Object ship, double liftNewtons) {
        if (shipId <= 0L || ship == null || liftNewtons <= 0) return;
        Acc a = acc(shipId);
        a.ship = ship;
        a.gasbagLift += liftNewtons;
    }

    public static void contributeBallast(long shipId, @Nullable Object ship, double downNewtons) {
        if (shipId <= 0L || ship == null || downNewtons <= 0) return;
        Acc a = acc(shipId);
        a.ship = ship;
        a.ballastDown += downNewtons;
    }

    /**
     * @param applyAtWorld 旋翼世界坐标；非空时按相对 CoM 产生升力力矩
     * @param integrity    0..1 桨健康
     */
    public static void contributeMain(long shipId, @Nullable Object ship, @Nullable Object applier,
                                      double mass, Vec3 liftWorld, double liftCap, double thrustCap,
                                      Vec3 dampForce, Vec3 dampTorque, Vec3 stabTorque, float power,
                                      boolean autoRotor, @Nullable Vec3 applyAtWorld, float integrity,
                                      float stressSu) {
        if (shipId <= 0L || ship == null) return;
        Acc a = acc(shipId);
        a.ship = ship;
        if (applier != null) a.applier = applier;
        if (mass > 1.0) a.mass = mass;
        float integ = Mth.clamp(integrity, 0f, 1f);
        liftCap *= integ;
        thrustCap *= integ;
        if (liftWorld != null && liftCap > 1.0) {
            a.liftFx += liftWorld.x * liftCap;
            a.liftFy += liftWorld.y * liftCap;
            a.liftFz += liftWorld.z * liftCap;
            a.liftCap += liftCap;
            if (applyAtWorld != null) {
                Vec3 com = VS2ReflectionHelper.getShipPos(ship);
                if (com != null) {
                    Vec3 r = applyAtWorld.subtract(com);
                    Vec3 F = liftWorld.normalize().scale(liftCap);
                    Vec3 tau = r.cross(F);
                    a.leverTx += tau.x;
                    a.leverTy += tau.y;
                    a.leverTz += tau.z;
                    a.liftMomentX += r.x * liftCap;
                    a.liftMomentZ += r.z * liftCap;
                    a.liftWeight += liftCap;
                }
            }
        }
        if (thrustCap > 0) a.thrustCap += thrustCap;
        addVec(a, dampForce, true);
        addVec(a, dampTorque, false);
        if (stabTorque != null) {
            a.stabTx += stabTorque.x;
            a.stabTy += stabTorque.y;
            a.stabTz += stabTorque.z;
        }
        if (power > 0f) {
            a.powerSum += Mth.clamp(power, 0f, 1f);
            a.powerSamples++;
        }
        a.rotorCount++;
        if (autoRotor) a.autoRotorCount++;
        a.integritySum += integ;
        a.integritySamples++;
        if (stressSu > 0f) a.stressDemand += stressSu;
        ACTIVE_ROTORS_UNTIL.put(shipId, System.nanoTime() + ACTIVE_ROTOR_HOLD_NANOS);
    }

    /** 兼容旧签名 */
    public static void contributeMain(long shipId, @Nullable Object ship, @Nullable Object applier,
                                      double mass, Vec3 liftWorld, double liftCap, double thrustCap,
                                      Vec3 dampForce, Vec3 dampTorque, Vec3 stabTorque, float power,
                                      boolean autoRotor) {
        contributeMain(shipId, ship, applier, mass, liftWorld, liftCap, thrustCap,
                dampForce, dampTorque, stabTorque, power, autoRotor, null, 1f, 0f);
    }

    public static void contributeTail(long shipId, @Nullable Object ship, @Nullable Object applier,
                                      double mass, Vec3 sideForce, double yawCap, float power,
                                      boolean autoRotor, float integrity, float stressSu) {
        if (shipId <= 0L || ship == null) return;
        Acc a = acc(shipId);
        a.ship = ship;
        if (applier != null) a.applier = applier;
        if (mass > 1.0) a.mass = mass;
        float integ = Mth.clamp(integrity, 0f, 1f);
        if (sideForce != null) addVec(a, sideForce.scale(integ), true);
        if (yawCap > 0) a.yawCap += yawCap * integ;
        if (power > 0f) {
            a.powerSum += Mth.clamp(power, 0f, 1f);
            a.powerSamples++;
        }
        a.rotorCount++;
        if (autoRotor) a.autoRotorCount++;
        a.integritySum += integ;
        a.integritySamples++;
        if (stressSu > 0f) a.stressDemand += stressSu;
        ACTIVE_ROTORS_UNTIL.put(shipId, System.nanoTime() + ACTIVE_ROTOR_HOLD_NANOS);
    }

    public static void contributeTail(long shipId, @Nullable Object ship, @Nullable Object applier,
                                      double mass, Vec3 sideForce, double yawCap, float power,
                                      boolean autoRotor) {
        contributeTail(shipId, ship, applier, mass, sideForce, yawCap, power, autoRotor, 1f, 0f);
    }

    public static float peekCollective(long shipId) {
        if (shipId <= 0L) return -1f;
        Float man = MANUAL_COLLECTIVE.get(shipId);
        if (man != null) return man;
        Float v = COLLECTIVE.get(shipId);
        return v == null ? -1f : v;
    }

    private static void addVec(Acc a, @Nullable Vec3 v, boolean force) {
        if (v == null || v.lengthSqr() < 1e-8) return;
        if (force) {
            a.dampFx += v.x;
            a.dampFy += v.y;
            a.dampFz += v.z;
        } else {
            a.dampTx += v.x;
            a.dampTy += v.y;
            a.dampTz += v.z;
        }
    }

    public static void flushAll() {
        flushSerial++;
        List<Long> ids = new ArrayList<>();
        ids.addAll(ACC.keySet());
        for (Long id : CMD.keySet()) {
            if (!ids.contains(id)) ids.add(id);
        }
        for (Long id : ALT.keySet()) {
            AltHold h = ALT.get(id);
            if (h != null && h.enabled && !ids.contains(id)) ids.add(id);
        }
        for (Long id : GYRO.keySet()) {
            GyroTarget g = GYRO.get(id);
            if (g != null && g.active && !ids.contains(id)) ids.add(id);
        }
        for (Long id : HEADING.keySet()) {
            HeadingHold hh = HEADING.get(id);
            if (hh != null && hh.enabled && !ids.contains(id)) ids.add(id);
        }
        if (ids.isEmpty()) return;

        long now = System.nanoTime();
        for (Long shipId : ids) {
            Acc a = ACC.remove(shipId);
            Cmd c = CMD.get(shipId);
            if (c != null && now > c.expireNanos) {
                CMD.remove(shipId, c);
                c = null;
            }
            AltHold h = ALT.get(shipId);
            GyroTarget g = GYRO.get(shipId);
            if (g != null && now > g.expireNanos) {
                g.active = false;
            }
            if (g != null && g.active) {
                slewGyroTowardDesired(g);
            }
            boolean gyroActive = g != null && g.active;
            boolean hdgHold = hasHeadingHold(shipId);
            if (a == null && c == null && !gyroActive && !hdgHold && (h == null || !h.enabled)) continue;
            if (a == null) {
                Object ship = null;
                if (c != null) ship = c.ship;
                if (ship == null && h != null) ship = h.ship;
                if (ship == null && g != null) ship = g.ship;
                if (ship == null) {
                    HeadingHold hh = HEADING.get(shipId);
                    if (hh != null) ship = hh.ship;
                }
                if (ship == null) ship = resolveShip(shipId);
                if (hdgHold) {
                    tickHeadingHold(shipId, ship);
                    c = CMD.get(shipId);
                }

                if (h != null) updateAltCurrentOnly(h);

                // 无旋翼 Acc：姿态 / 偏航仍要打出力矩（含有 TAOV 时的悬停转向）
                boolean needAtt = gyroActive
                        || (c != null && (Math.abs(c.pitch) > 0.01 || Math.abs(c.roll) > 0.01));
                boolean needYaw = c != null && Math.abs(c.pivot) > 0.01;
                if (ship != null && (needYaw || (needAtt && !hasTaovHelmInducer(ship)))) {
                    flushAttitudeOnly(shipId, ship, c, g, now);
                } else if (ship != null && needAtt && hasTaovHelmInducer(ship)) {
                    // TAOV 管俯仰滚转；偏航若也有则上面已覆盖。仅姿态时仍靠 mixin。
                }

                if (c != null || h != null || gyroActive || hdgHold) {
                    float col = updateCollective(shipId, h,
                            c != null ? (float) c.thrust : 0f, 1f, 0);
                    Flags f = FLAGS.get(shipId);
                    publishSnapshot(shipId, 0f,
                            c != null ? (float) c.thrust : 0f,
                            c != null ? (float) c.pivot : 0f,
                            0f, 0f, 0, h, 0f, col, 0,
                            0f, 0f, peekStressDemand(shipId),
                            f == null || f.stabilize,
                            f != null && f.boost && now < f.boostUntilNanos,
                            1f);
                }
                continue;
            }
            try {
                flushOne(shipId, a, c, h, now);
            } catch (Throwable ignored) {
            }
        }
    }

    /** 仅姿态/偏航力矩（无升力/推力），避免无桨船点仪表无反应。 */
    private static void flushAttitudeOnly(long shipId, Object ship, @Nullable Cmd c,
                                          @Nullable GyroTarget g, long now) {
        Object applier = VsPhysics.attachApplier(ship);
        if (applier == null) return;
        double mass = VSCompat.getShipMass(ship);
        if (!Double.isFinite(mass) || mass < 1.0) mass = 50_000.0;
        float power = 1f;
        Vec3 torque = Vec3.ZERO;
        Vec3 forward = shipForwardWorld(ship);
        boolean taov = hasTaovHelmInducer(ship);
        if (c != null) {
            if (!taov) {
                if (Math.abs(c.pitch) > 0.01) {
                    torque = torque.add(shipRightWorld(ship).scale(c.pitch * mass * 8.0 * power));
                }
                if (Math.abs(c.roll) > 0.01) {
                    torque = torque.add(forward.scale(c.roll * mass * 8.0 * power));
                }
            }
            if (Math.abs(c.pivot) > 0.01) {
                // 航向保持时略加强：TAOV 悬停几乎无舵效
                double yGain = hasHeadingHold(shipId) ? 0.55 : 0.28;
                torque = torque.add(new Vec3(0, c.pivot * mass * yGain * power * (taov ? 1.0 : 0.75), 0));
            }
        }
        if (!taov && g != null && g.active && now <= g.expireNanos) {
            torque = torque.add(computeGyroTorque(ship, mass, power, g.tx, g.ty, g.tz));
        }
        if (torque.lengthSqr() > 1.0) {
            VsPhysics.applyTorque(ship, applier, torque);
        }
    }

    private static void updateAltCurrentOnly(AltHold h) {
        Object s = h.ship;
        if (s == null) return;
        double y = VSCompat.getShipCenterY(s);
        if (Double.isFinite(y)) h.currentY = y;
    }

    private static void flushOne(long shipId, Acc a, @Nullable Cmd c, @Nullable AltHold h, long now) {
        Object ship = a.ship;
        if (ship == null && c != null) ship = c.ship;
        if (ship == null && h != null) ship = h.ship;
        if (ship == null) {
            ship = resolveShip(shipId);
            if (ship == null) return;
        }
        if (h != null) h.ship = ship;

        if (hasHeadingHold(shipId)) {
            tickHeadingHold(shipId, ship);
            c = CMD.get(shipId);
        }
        GyroTarget gSlew = GYRO.get(shipId);
        if (gSlew != null && gSlew.active) {
            slewGyroTowardDesired(gSlew);
        }

        Flags f = flags(shipId);
        if (f.boost && now > f.boostUntilNanos) f.boost = false;

        float power = a.powerSamples > 0
                ? Mth.clamp(a.powerSum / a.powerSamples, 0f, 1f)
                : (a.rotorCount > 0 || a.gasbagLift > 0 ? LIMP_POWER : 0f);
        if (a.overstressed) {
            power *= 0.55f;
        }
        if (f.boost) {
            power = Math.min(1.45f, power * BOOST_MULT);
        }

        double thrustCmd = c != null ? c.thrust : 0.0;
        double pivotCmd = c != null ? c.pivot : 0.0;
        double pitchCmd = c != null ? c.pitch : 0.0;
        double rollCmd = c != null ? c.roll : 0.0;

        if (a.applier == null) {
            a.applier = VsPhysics.attachApplier(ship);
        }

        Vec3 liftDir = new Vec3(0, 1, 0);
        if (a.liftCap > 1.0) {
            Vec3 raw = new Vec3(a.liftFx, a.liftFy, a.liftFz);
            if (raw.lengthSqr() > 1e-8) liftDir = raw.normalize();
        }

        double liftScale = 1.0;
        double altForce = 0.0;
        boolean hasPoweredLift = a.rotorCount > 0 && a.powerSamples > 0;
        if (!hasPoweredLift && a.gasbagLift <= 0 && a.rotorCount > 0) {
            // 无 Create：旋翼 limp，缓慢下沉
            liftScale = 0.40;
        }
        if (h != null && h.enabled && (a.rotorCount > 0 || a.gasbagLift > 0)) {
            double y = VSCompat.getShipCenterY(ship);
            if (Double.isFinite(y)) h.currentY = y;
            h.controlTick++;
            double altLiftCap = a.mass * GRAVITY * HOVER_MARGIN + a.gasbagLift;
            if (h.controlTick >= ALT_CONTROL_INTERVAL) {
                h.controlTick = 0;
                altForce = computeAltitudeForce(h, a.mass, altLiftCap, power);
            } else {
                altForce = h.lastForce;
            }
            double err = h.targetY - h.currentY;
            liftScale = Mth.clamp(1.0 + Mth.clamp((float) (err * 0.04), -0.35f, 0.35f), 0.55, 1.35);
            if (!hasPoweredLift && a.gasbagLift > 0) {
                liftScale = Mth.clamp(liftScale, 0.85, 1.15);
            }
        }

        Vec3 forward = shipForwardWorld(ship);
        Vec3 force = Vec3.ZERO;

        // 升力按「整船悬停需求」归一，避免 N 桨各按整船质量叠加 → 偏心侧飞
        double hoverNeed = a.mass * GRAVITY * HOVER_MARGIN;
        double liftMag = 0.0;
        double leverScale = 0.0;
        boolean taovHelm = hasTaovHelmInducer(ship);
        boolean gyroActive = hasActiveGyro(shipId);
        if (a.liftCap > 1.0 && hoverNeed > 1.0) {
            double authority = a.liftCap / hoverNeed; // ≈ Σ(spin×mult)，与桨数成正比
            // 够悬停就给 hoverNeed；多余桨只给少量爬升余量，不线性加倍
            double authorityFactor = Mth.clamp(0.55 + 0.45 * Math.min(authority, 2.5), 0.2, 1.35);
            liftMag = hoverNeed * power * liftScale * authorityFactor;
            if (authority < 0.45) {
                liftMag *= authority / 0.45;
            }
            leverScale = liftMag / a.liftCap;
            // 有陀螺姿态且无 TAOV：升力只走世界竖直，避免抬头→侧飞耦合
            if (gyroActive && !taovHelm) {
                force = force.add(new Vec3(0, liftMag, 0));
            } else {
                force = force.add(liftDir.scale(liftMag));
            }
        }
        if (a.gasbagLift > 1.0) {
            force = force.add(new Vec3(0, a.gasbagLift, 0));
        }
        if (a.ballastDown > 1.0) {
            force = force.add(new Vec3(0, -a.ballastDown, 0));
        }
        if (Math.abs(altForce) > 1.0) {
            force = force.add(new Vec3(0, altForce, 0));
        }
        if (Math.abs(thrustCmd) > 0.01 && a.thrustCap > 1.0) {
            double thrustNeed = a.mass * GRAVITY * THRUST_MARGIN;
            double tAuth = a.thrustCap / Math.max(thrustNeed, 1.0);
            double tFactor = Mth.clamp(0.55 + 0.45 * Math.min(tAuth, 2.5), 0.2, 1.35);
            force = force.add(forward.scale(thrustCmd * thrustNeed * power * tFactor));
        }
        // 阻尼按桨数均摊，避免多桨把阻尼叠到离谱
        double dampDiv = Math.max(1, a.rotorCount);
        force = force.add(new Vec3(a.dampFx, a.dampFy, a.dampFz).scale(power / dampDiv));

        Vec3 torque = new Vec3(a.dampTx, a.dampTy, a.dampTz).scale(power / dampDiv)
                .add(new Vec3(a.leverTx, a.leverTy, a.leverTz).scale(leverScale));

        // 有 TAOV 战舰舵时：俯仰/滚转交给 TAOV rot_stab（mixin 注入 target_up）
        // 偏航仍由总线打世界 Y 力矩——TAOV 原版静止时速度耦合≈0，航向仪否则无效
        if (!taovHelm) {
            if (f.stabilize && !gyroActive) {
                torque = torque.add(new Vec3(a.stabTx, a.stabTy, a.stabTz).scale(power / dampDiv));
            }
            if (Math.abs(pitchCmd) > 0.01) {
                Vec3 right = shipRightWorld(ship);
                double pitchTau = pitchCmd * a.mass * 8.0 * power;
                torque = torque.add(right.scale(pitchTau));
            }
            if (Math.abs(rollCmd) > 0.01) {
                double rollTau = rollCmd * a.mass * 8.0 * power;
                torque = torque.add(forward.scale(rollTau));
            }
            GyroTarget gyro = GYRO.get(shipId);
            if (gyro != null && gyro.active && System.nanoTime() <= gyro.expireNanos) {
                torque = torque.add(computeGyroTorque(ship, a.mass, power,
                        gyro.tx, gyro.ty, gyro.tz));
            } else if (gyro != null && System.nanoTime() > gyro.expireNanos) {
                gyro.active = false;
            }
        }
        if (Math.abs(pivotCmd) > 0.01) {
            double yawNeed = a.mass * (hasHeadingHold(shipId) ? 0.55 : 0.28);
            double yFactor = taovHelm ? 1.0
                    : (a.yawCap > 1.0
                    ? Mth.clamp(0.55 + 0.45 * Math.min(a.yawCap / Math.max(yawNeed, 1.0), 2.0), 0.2, 1.25)
                    : 0.75);
            float yawPower = Math.max(power, 0.45f);
            torque = torque.add(new Vec3(0, pivotCmd * yawNeed * yawPower * yFactor, 0));
        }
        Vec3 recoil = RECOIL.remove(shipId);
        if (recoil != null) {
            torque = torque.add(recoil);
        }

        if (force.lengthSqr() > 1.0) {
            VsPhysics.applyForce(ship, a.applier, force);
        }
        if (torque.lengthSqr() > 1.0) {
            VsPhysics.applyTorque(ship, a.applier, torque);
        }

        float collective = updateCollective(shipId, h, (float) thrustCmd, power, a.autoRotorCount);
        float liftMargin = (float) ((liftMag + a.gasbagLift)
                / Math.max(a.mass * GRAVITY, 1.0) - 1.0);
        float ecc = 0f;
        if (a.liftWeight > 1.0) {
            double ex = a.liftMomentX / a.liftWeight;
            double ez = a.liftMomentZ / a.liftWeight;
            ecc = (float) Math.sqrt(ex * ex + ez * ez);
        }
        float stress = Math.max(8f, a.stressDemand);
        STRESS_DEMAND.put(shipId, stress);
        float integAvg = a.integritySamples > 0 ? a.integritySum / a.integritySamples : 1f;

        publishSnapshot(shipId, power, (float) thrustCmd, (float) pivotCmd,
                (float) ((liftMag + a.gasbagLift) / 1000.0),
                (float) (a.mass * GRAVITY * THRUST_MARGIN * power / 1000.0),
                a.rotorCount, h, (float) (altForce / 1000.0),
                collective, a.autoRotorCount,
                liftMargin, ecc, stress,
                f.stabilize, f.boost, integAvg);
        maybeLogDrift(shipId, ship, thrustCmd, pivotCmd, altForce, a);
    }

    private static void maybeLogDrift(long shipId, Object ship, double thrustCmd, double pivotCmd,
                                      double altForce, Acc a) {
        if (!HELM_DIAG || ship == null) return;
        long now = System.nanoTime();
        Long last = LAST_DRIFT_LOG.get(shipId);
        if (last != null && now - last < 2_000_000_000L) return;
        LAST_DRIFT_LOG.put(shipId, now);
        Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
        if (vel == null) vel = Vec3.ZERO;
        double horiz = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        RadarAddonMod.LOGGER.info(
                "[HelmDrift] ship={} thrustCmd={}/ pivotCmd={}/ altF={}/kN rotors={} gasbag={}/kN velH={}/ velY={}/ hdgHold={} gyro={}",
                shipId,
                String.format("%.2f", thrustCmd), String.format("%.2f", pivotCmd),
                String.format("%.1f", altForce / 1000.0),
                a.rotorCount, String.format("%.1f", a.gasbagLift / 1000.0),
                String.format("%.3f", horiz), String.format("%.3f", vel.y),
                hasHeadingHold(shipId), hasActiveGyro(shipId));
    }

    private static float updateCollective(long shipId, @Nullable AltHold h, float thrustCmd,
                                          float power, int autoRotors) {
        Float man = MANUAL_COLLECTIVE.get(shipId);
        if (man != null) {
            COLLECTIVE.put(shipId, man);
            return man;
        }
        boolean drive = (h != null && h.enabled) || Math.abs(thrustCmd) > 0.04f;
        if (!drive) {
            COLLECTIVE.remove(shipId);
            return -1f;
        }
        float col = HOVER_COLLECTIVE;
        if (h != null && h.enabled) {
            float err = (float) (h.targetY - h.currentY);
            col += Mth.clamp(err * 0.055f, -0.42f, 0.42f);
            if (h.lastForce < 0) {
                double mass = 50_000;
                col += Mth.clamp((float) (h.lastForce / (mass * 40.0)), -0.28f, 0f);
            }
        }
        col += Math.abs(thrustCmd) * 0.40f;
        col *= 0.70f + 0.30f * Mth.clamp(power, 0.15f, 1f);
        col = Mth.clamp(col, 0.12f, 1.0f);
        COLLECTIVE.put(shipId, col);
        return col;
    }

    private static double computeAltitudeForce(AltHold h, double mass, double liftCap, float power) {
        mass = Math.max(5_000.0, mass);
        Object ship = h.ship;
        double velY = ship != null ? VSCompat.getShipVelocityY(ship) : 0.0;
        if (!Double.isFinite(velY)) velY = 0.0;
        double accelY = (velY - h.lastVelY) / ALT_DT;
        h.lastVelY = velY;

        double err = h.targetY - h.currentY;
        double absErr = Math.abs(err);
        double maxForce = Math.max(liftCap * 1.5, mass * 60.0) * Math.max(0.15, power);
        int dir = err > 0.15 ? 1 : (err < -0.15 ? -1 : 0);

        if (dir == 0 || absErr < ARRIVE_ERR) {
            boolean locked = Math.abs(velY) < HOLD_LOCK_VEL && absErr < HOLD_LOCK_ERR;
            if (locked) {
                h.holdBias = h.holdBias * 0.995 + h.lastForce * 0.005;
                h.lastForce = h.lastForce * 0.85 + h.holdBias * 0.15;
            } else {
                double kp = mass * 2.0;
                double kd = mass * 12.0;
                double pd = kp * err - kd * velY;
                double ki = mass * (Math.abs(velY) < 0.15 ? 2.0 : 0.8);
                h.holdBias += ki * err * ALT_DT;
                if (Math.abs(velY) < 0.20) {
                    double eqGuess = h.holdBias + kp * err;
                    h.holdBias = h.holdBias * 0.90 + eqGuess * 0.10;
                }
                double cmd = h.holdBias + pd;
                cmd = Mth.clamp((float) cmd, (float) -maxForce, (float) maxForce);
                h.holdBias = Mth.clamp((float) h.holdBias, (float) (-maxForce * 0.75), (float) (maxForce * 0.75));
                h.lastForce = h.lastForce * 0.30 + cmd * 0.70;
            }
            return h.lastForce;
        }

        double vDes = desiredSpeed(absErr);
        double speedToward = velY * dir;
        double accelToward = accelY * dir;
        double speedErr = vDes - speedToward;
        double cmd = h.lastForce;

        if (speedErr > 0.12) {
            double step = mass * (accelToward > 1.5 ? 0.8 : (accelToward > 0.4 ? 2.0 : 3.5));
            step *= Mth.clamp(0.35 + speedErr / Math.max(vDes, 0.4), 0.35, 2.2);
            cmd += dir * step;
        } else if (speedErr < -0.12) {
            double step = mass * (accelToward > 0.6 ? 4.0 : 2.2);
            if (absErr < 4.0) step *= 1.3;
            cmd -= dir * step;
            if (absErr < 3.5) cmd -= velY * mass * 2.2;
        } else {
            cmd += dir * mass * 0.2 * Math.signum(speedErr);
        }

        cmd = Mth.clamp((float) cmd, (float) -maxForce, (float) maxForce);
        h.holdBias = Mth.clamp((float) (h.holdBias * 0.985 + cmd * 0.015),
                (float) (-maxForce * 0.7), (float) (maxForce * 0.7));
        h.lastForce = h.lastForce * 0.55 + cmd * 0.45;
        return h.lastForce;
    }

    private static double desiredSpeed(double absErr) {
        if (absErr < 1.2) return 0.08 + absErr * 0.08;
        if (absErr < 3.0) return 0.18 + (absErr - 1.2) * 0.22;
        if (absErr < 8.0) return 0.55 + (absErr - 3.0) * 0.25;
        if (absErr < 25.0) return 1.8 + (absErr - 8.0) * 0.14;
        return 5.0;
    }

    private static void publishSnapshot(long shipId, float power, float thrustCmd, float pivotCmd,
                                        float liftKN, float thrustKN, int rotors,
                                        @Nullable AltHold h, float altForceKN,
                                        float collective, int autoRotors,
                                        float liftMargin, float eccentricity, float stressSU,
                                        boolean stabilize, boolean boost, float integrityAvg) {
        float tgt = h != null ? (float) h.targetY : 0f;
        float cur = h != null ? (float) h.currentY : 0f;
        boolean auto = h != null && h.enabled;
        Snapshot snap = new Snapshot(shipId, power, thrustCmd, pivotCmd, liftKN, thrustKN, rotors,
                tgt, cur, auto, altForceKN, collective, autoRotors,
                liftMargin, eccentricity, stressSU, stabilize, boost, integrityAvg,
                System.currentTimeMillis() + 1500L);
        CLIENT.put(shipId, snap);

        int sig = (Float.floatToIntBits(snap.power) * 31)
                ^ (Float.floatToIntBits(snap.thrustCmd) * 17)
                ^ (Float.floatToIntBits(snap.pivotCmd) * 13)
                ^ (Float.floatToIntBits(snap.targetAlt) * 7)
                ^ (Float.floatToIntBits(snap.collective) * 11)
                ^ (Float.floatToIntBits(snap.liftMargin) * 5)
                ^ (snap.altAuto ? 1 : 0)
                ^ (snap.boost ? 2 : 0)
                ^ (snap.stabilize ? 4 : 0)
                ^ (snap.autoRotors * 19)
                ^ snap.rotors;
        Integer prev = LAST_BROADCAST.get(shipId);
        boolean due = (flushSerial & 3) == 0;
        if (prev != null && prev == sig && !due) return;
        LAST_BROADCAST.put(shipId, sig);
        try {
            com.yourname.radaraddon.network.RadarAddonNetwork.INSTANCE.send(
                    net.minecraftforge.network.PacketDistributor.ALL.noArg(),
                    com.yourname.radaraddon.network.AirshipBusStatusPacket.from(snap));
        } catch (Throwable ignored) {
        }
    }

    /** 舰首世界方向。与 {@link VS2ReflectionHelper#getShipForward} 一致：船坞局部 +Z。 */
    private static Vec3 shipForwardWorld(Object ship) {
        Vec3 local = new Vec3(0, 0, 1);
        Vec3 w = VSCompat.transformDirectionToWorld(ship, local);
        if (w == null || w.lengthSqr() < 1e-8) return new Vec3(0, 0, 1);
        return w.normalize();
    }

    private static Vec3 shipRightWorld(Object ship) {
        Vec3 local = new Vec3(1, 0, 0);
        Vec3 w = VSCompat.transformDirectionToWorld(ship, local);
        if (w == null || w.lengthSqr() < 1e-8) return new Vec3(1, 0, 0);
        return w.normalize();
    }

    private static Vec3 shipUpWorld(Object ship) {
        Vec3 local = new Vec3(0, 1, 0);
        Vec3 w = VSCompat.transformDirectionToWorld(ship, local);
        if (w == null || w.lengthSqr() < 1e-8) return new Vec3(0, 1, 0);
        return w.normalize();
    }

    /**
     * 对齐 Clockwork {@code gyroStabilizer}：α ≈ axis·angle − ω，τ ≈ I·α。
     * 无完整惯性张量时用 mass×8 近似。
     */
    private static Vec3 computeGyroTorque(Object ship, double mass, float power,
                                          double tx, double ty, double tz) {
        Vec3 shipUp = shipUpWorld(ship);
        Vec3 target = new Vec3(tx, ty, tz);
        if (target.lengthSqr() < 1e-8) target = new Vec3(0, 1, 0);
        else target = target.normalize();
        double cos = Mth.clamp(shipUp.dot(target), -1.0, 1.0);
        double angle = Math.acos(cos);
        Vec3 ideal = Vec3.ZERO;
        if (angle > 0.01) {
            Vec3 axis = shipUp.cross(target);
            if (axis.lengthSqr() > 1e-10) {
                ideal = axis.normalize().scale(angle);
            }
        }
        Vec3 omega = VS2ReflectionHelper.getShipOmega(ship);
        if (omega == null) omega = Vec3.ZERO;
        ideal = ideal.subtract(omega);
        double inertia = Math.max(mass, 1.0) * 8.0;
        double strength = 0.12 * Mth.clamp(power, 0.15f, 1.45f);
        return ideal.scale(inertia * strength);
    }

    /** 读船姿态：俯仰/滚转/航向（度）。航向：0=北(-Z)，90=东(+X)，与原版指南针一致。 */
    public static float[] peekAttitudeDeg(Object ship) {
        if (ship == null) return new float[]{0f, 0f, 0f};
        Vec3 forward = shipForwardWorld(ship);
        Vec3 up = shipUpWorld(ship);
        Vec3 right = shipRightWorld(ship);
        float pitch = (float) Math.toDegrees(Math.asin(Mth.clamp(forward.y, -1.0, 1.0)));
        float roll = (float) Math.toDegrees(Math.atan2(right.y, up.y));
        // 水平投影：atan2(+X, −Z)；若误用船坞 −Z 当舰首，南北会整体反 180°
        double hx = forward.x;
        double hz = forward.z;
        double hLen = Math.sqrt(hx * hx + hz * hz);
        float heading = 0f;
        if (hLen > 1e-6) {
            heading = (float) Math.toDegrees(Math.atan2(hx / hLen, -hz / hLen));
            if (heading < 0) heading += 360f;
        }
        return new float[]{pitch, roll, heading};
    }

    @Nullable
    private static Object resolveShip(long shipId) {
        try {
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) return null;
            for (var level : server.getAllLevels()) {
                Object s = VS2ReflectionHelper.getShipById(level, shipId);
                if (s != null) return s;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Nullable
    public static Snapshot clientSnapshot(long shipId) {
        if (shipId <= 0L) return null;
        Snapshot s = CLIENT.get(shipId);
        if (s == null || !s.alive()) {
            if (s != null) CLIENT.remove(shipId, s);
            return null;
        }
        return s;
    }

    public static void putClientSnapshot(Snapshot snap) {
        if (snap == null || snap.shipId <= 0L) return;
        CLIENT.put(snap.shipId, snap);
    }

    @Nullable
    public static Snapshot serverPeek(long shipId) {
        return CLIENT.get(shipId);
    }

    public static float[] peekCommands(long shipId) {
        Cmd c = CMD.get(shipId);
        if (c == null || System.nanoTime() > c.expireNanos) return new float[]{0f, 0f, 0f, 0f};
        return new float[]{(float) c.thrust, (float) c.pivot, (float) c.pitch, (float) c.roll};
    }

    public static float[] peekAltitude(long shipId) {
        AltHold h = ALT.get(shipId);
        if (h == null) return new float[]{80f, 80f, 0f, 0f};
        return new float[]{(float) h.targetY, (float) h.currentY, h.enabled ? 1f : 0f,
                (float) (h.lastForce / 1000.0)};
    }
}
