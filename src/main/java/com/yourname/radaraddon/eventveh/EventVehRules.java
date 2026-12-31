package com.yourname.radaraddon.eventveh;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * PL-010 活动载具：纯规则（无 Minecraft 类型），服务端判定与离线测试共用同一份。
 * 权限/开关、冷却、超距判定（"阵亡"）、名字、5×5 区块固定区、锚定船本地区、速率、召唤点与朝向。
 * 顶层类。
 */
public final class EventVehRules {

    /** OP 判定权限级别（用户 11-03 定：2）。 */
    public static final int OP_LEVEL = 2;
    public static final int COOLDOWN_DEFAULT = 30;
    public static final int COOLDOWN_MIN = 0;
    public static final int COOLDOWN_MAX = 600;
    public static final int MAX_ENTRIES = 64;
    public static final int MAX_BINDS = 16;
    public static final int MAX_NAME = 32;
    public static final int MAX_PLAYER_NAME = 16;
    public static final int MAX_DIM = 64;
    /** 超距判定默认 300 格（OP 可调）。 */
    public static final int LEASH_DEFAULT = 300;
    public static final int LEASH_MIN = 32;
    public static final int LEASH_MAX = 4096;
    /** 主动召唤防连点 10 秒（不是冷却）。 */
    public static final long SUMMON_GAP_MS = 10_000L;
    /** VMod 异步采集/放出最长等待。 */
    public static final long PENDING_TIMEOUT_MS = 60_000L;
    /** 单个蓝图文件上限。这是活动库的存储上限，不是玩家船尺寸上限。 */
    public static final long MAX_FILE_BYTES = 16L * 1024L * 1024L;
    /** 5×5 区块：中心区块 ±2。 */
    public static final int ZONE_HALF_CHUNKS = 2;
    /** 锚定船区：本地坐标下船坞盒中心 ±40 格（= 5 区块见方）。 */
    public static final double ANCHOR_HALF = ZONE_HALF_CHUNKS * 16 + 8;
    /** 锚区竖直：锚船包围盒上下各 +32（用户 11-03 定）。 */
    public static final double ANCHOR_BELOW = 32.0;
    public static final double ANCHOR_ABOVE = 32.0;
    public static final double CAPTURE_RANGE = 160.0;
    public static final double SUMMON_AHEAD = 4.0;
    public static final long RATE_MS = 1000L;
    public static final int FIXED_ZONES = 2;

    private static final Pattern PLAYER = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final Pattern UUID_FILE = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private EventVehRules() {}

    /** 召唤/面板使用资格。null = 可用。 */
    public static String canUse(boolean enabled, boolean nonOpAllowed, boolean isOp) {
        if (!enabled) return "活动未开启";
        if (!isOp && !nonOpAllowed) return "活动暂只对 OP 开放";
        return null;
    }

    public static String canCapture(boolean enabled, boolean captureMode, boolean isOp) {
        if (!enabled) return "活动未开启，无法采集载具";
        if (!isOp) return "只有 OP 可以采集活动载具";
        if (!captureMode) return "采集模式未开启";
        return null;
    }

    public static int clampCooldown(int seconds) {
        return Math.max(COOLDOWN_MIN, Math.min(COOLDOWN_MAX, seconds));
    }

    public static long cooldownUntil(long nowMs, int seconds) {
        return nowMs + clampCooldown(seconds) * 1000L;
    }

    /** 已有冷却与新冷却取较晚者（重复判定不缩短冷却）。 */
    public static long extendCooldown(long currentUntil, long nowMs, int seconds) {
        return Math.max(currentUntil, cooldownUntil(nowMs, seconds));
    }

    public static long cooldownLeftMs(long untilMs, long nowMs) {
        return Math.max(0L, untilMs - nowMs);
    }

    public static int clampLeash(int blocks) {
        return Math.max(LEASH_MIN, Math.min(LEASH_MAX, blocks));
    }

    /**
     * 超距判定（用户 11-03 定的"阵亡"）：玩家在线时，与自己在场实例任一船世界包围盒最近点的距离 &gt; leash，
     * 或玩家与实例不在同一维度 → 判定失踪。distToNearest 为负表示查不到船（不判，交给清理）。
     */
    public static boolean leashBroken(boolean online, boolean sameDim, double distToNearest, int leash) {
        if (!online) return false;
        if (!sameDim) return true;
        if (!(distToNearest >= 0.0)) return false;
        return distToNearest > clampLeash(leash);
    }

    /** 点到轴对齐盒最近点距离（盒内为 0）。box={minX,minY,minZ,maxX,maxY,maxZ}；坏盒返回 -1。 */
    public static double distToBox(double px, double py, double pz, double[] box) {
        if (box == null || box.length < 6) return -1.0;
        double dx = Math.max(Math.max(box[0] - px, 0.0), px - box[3]);
        double dy = Math.max(Math.max(box[1] - py, 0.0), py - box[4]);
        double dz = Math.max(Math.max(box[2] - pz, 0.0), pz - box[5]);
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return Double.isFinite(d) ? d : -1.0;
    }

    /** 主动召唤防连点：距上次召唤 &lt; 10 s 拒绝。 */
    public static long summonGapLeftMs(long lastSummonMs, long nowMs) {
        if (lastSummonMs <= 0L || nowMs < lastSummonMs) return 0L;
        return Math.max(0L, SUMMON_GAP_MS - (nowMs - lastSummonMs));
    }

    public static boolean rateOk(long lastMs, long nowMs) {
        return nowMs - lastMs >= RATE_MS || nowMs < lastMs;
    }

    /** 载具名：去颜色码/控制字符，裁到 32 字；空返回 null。 */
    public static String sanitizeName(String raw) {
        if (raw == null) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§') { i++; continue; }
            if (Character.isISOControl(c)) continue;
            sb.append(c);
        }
        String s = sb.toString().trim();
        if (s.isEmpty()) return null;
        if (s.length() > MAX_NAME) s = s.substring(0, MAX_NAME).trim();
        return s.isEmpty() ? null : s;
    }

    /** 玩家名归一（小写）；非法返回 null。 */
    public static String normPlayer(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (!PLAYER.matcher(s).matches()) return null;
        return s.toLowerCase(Locale.ROOT);
    }

    /** 蓝图文件名只允许小写 UUID，防目录穿越。 */
    public static boolean safeFileId(String id) {
        return id != null && UUID_FILE.matcher(id).matches();
    }

    /** 固定区：玩家所在区块与中心区块切比雪夫距离 ≤ 2。 */
    public static boolean inFixedZone(int zoneCx, int zoneCz, int playerCx, int playerCz) {
        return Math.abs(playerCx - zoneCx) <= ZONE_HALF_CHUNKS && Math.abs(playerCz - zoneCz) <= ZONE_HALF_CHUNKS;
    }

    /**
     * 锚定船区：玩家位置已换到船本地（船坞）坐标；box = 船坞盒 {minX,minY,minZ,maxX,maxY,maxZ}。
     * 水平以盒中心 ±40，竖直从盒底 −8 到盒顶 +96（含甲板上方）。
     */
    public static boolean inAnchorZone(double lx, double ly, double lz, double[] box) {
        if (box == null || box.length < 6) return false;
        if (!Double.isFinite(lx) || !Double.isFinite(ly) || !Double.isFinite(lz)) return false;
        double cx = (box[0] + box[3]) * 0.5;
        double cz = (box[2] + box[5]) * 0.5;
        if (Math.abs(lx - cx) > ANCHOR_HALF || Math.abs(lz - cz) > ANCHOR_HALF) return false;
        return ly >= box[1] - ANCHOR_BELOW && ly <= box[4] + ANCHOR_ABOVE;
    }

    /** 轴对齐盒相交（开区间，贴边不算）。{minX,minY,minZ,maxX,maxY,maxZ} */
    public static boolean boxesOverlap(double[] a, double[] b) {
        if (a == null || b == null || a.length < 6 || b.length < 6) return false;
        return a[0] < b[3] && a[3] > b[0] && a[1] < b[4] && a[4] > b[1] && a[2] < b[5] && a[5] > b[2];
    }

    /**
     * 世界点 → 船本地：先减船位置，再用单位四元数 (x,y,z,w) 的逆旋转，再加本地锚点。
     * 生产路径用 VsPhysics.pointToLocal；这里给离线仿真对照用。
     */
    public static double[] worldToLocal(double wx, double wy, double wz,
                                        double px, double py, double pz,
                                        double qx, double qy, double qz, double qw,
                                        double ax, double ay, double az) {
        double vx = wx - px, vy = wy - py, vz = wz - pz;
        // 逆旋转 = 共轭四元数
        double ix = -qx, iy = -qy, iz = -qz, iw = qw;
        double tx = 2.0 * (iy * vz - iz * vy);
        double ty = 2.0 * (iz * vx - ix * vz);
        double tz = 2.0 * (ix * vy - iy * vx);
        double rx = vx + iw * tx + (iy * tz - iz * ty);
        double ry = vy + iw * ty + (iz * tx - ix * tz);
        double rz = vz + iw * tz + (ix * ty - iy * tx);
        return new double[]{rx + ax, ry + ay, rz + az};
    }

    /** 水平方向角：R_y(θ) 把 +X 转到 (cosθ, 0, -sinθ)，故 θ = atan2(-z, x)。与 joml rotateY 同号。 */
    public static double yawOf(double x, double z) {
        if (Math.abs(x) < 1e-9 && Math.abs(z) < 1e-9) return 0.0;
        return Math.atan2(-z, x);
    }

    /**
     * 召唤朝向：保持"载具相对召唤者"与"载具相对采集 OP"一致。
     * shipYaw = 采集时船 +X 轴的方向角；opYaw / summonerYaw = 两人视线方向角。
     */
    public static double spawnYaw(double shipYaw, double opYaw, double summonerYaw) {
        double y = shipYaw + (summonerYaw - opYaw);
        y = Math.IEEEremainder(y, Math.PI * 2.0);
        return Double.isFinite(y) ? y : 0.0;
    }

    /**
     * 召唤中心：玩家水平视线前方 SUMMON_AHEAD + 保守方盒在视线方向的支撑长度（任何朝向的载具都不压到玩家），
     * 竖直抬到脚下 + hy + 1。返回 {x, y, z}。
     */
    public static double[] summonCenter(double px, double py, double pz, double lookX, double lookZ,
                                        double hx, double hy, double hz) {
        double len = Math.sqrt(lookX * lookX + lookZ * lookZ);
        double dx = len < 1e-6 ? 0.0 : lookX / len;
        double dz = len < 1e-6 ? 1.0 : lookZ / len;
        double r = Math.hypot(Math.abs(hx), Math.abs(hz));
        // 保守盒是半径 r 的正方形，它在视线方向的支撑长度 = r(|dx|+|dz|)，斜向最多 r√2
        double ahead = SUMMON_AHEAD + r * (Math.abs(dx) + Math.abs(dz));
        return new double[]{px + dx * ahead, py + Math.abs(hy) + 1.0, pz + dz * ahead};
    }

    /** 召唤占位盒（保守：水平取半径 r 见方）。 */
    public static double[] summonBox(double[] c, double hx, double hy, double hz) {
        double r = Math.hypot(Math.abs(hx), Math.abs(hz));
        double h = Math.abs(hy);
        return new double[]{c[0] - r, c[1] - h, c[2] - r, c[0] + r, c[1] + h, c[2] + r};
    }
}
