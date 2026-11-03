package com.yourname.radaraddon.eventveh;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * PL-010 活动载具：纯规则（无 Minecraft 类型），服务端判定与离线测试共用同一份。
 * 权限/开关、冷却、名字、5×5 区块固定区、锚定船本地区、速率、包围盒相交。
 * 顶层类。
 */
public final class EventVehRules {

    /** OP 判定权限级别：与 vsphys GUI（PhysDiagActionPacket 要 3）一致。 */
    public static final int OP_LEVEL = 3;
    public static final int COOLDOWN_DEFAULT = 30;
    public static final int COOLDOWN_MIN = 0;
    public static final int COOLDOWN_MAX = 600;
    public static final int MAX_ENTRIES = 64;
    public static final int MAX_BINDS = 16;
    public static final int MAX_NAME = 32;
    public static final int MAX_PLAYER_NAME = 16;
    public static final int MAX_DIM = 64;
    /** 单个蓝图文件上限（压缩后）。这是活动库的存储上限，不是玩家船尺寸上限。 */
    public static final long MAX_FILE_BYTES = 16L * 1024L * 1024L;
    /** 5×5 区块：中心区块 ±2。 */
    public static final int ZONE_HALF_CHUNKS = 2;
    /** 锚定船区：本地坐标下船坞盒中心 ±40 格（= 5 区块见方）。 */
    public static final double ANCHOR_HALF = ZONE_HALF_CHUNKS * 16 + 8;
    public static final double ANCHOR_BELOW = 8.0;
    public static final double ANCHOR_ABOVE = 96.0;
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

    /** OP 采集：只看 OP 与采集模式（总开关关时 OP 也能备车）。 */
    public static String canCapture(boolean captureMode, boolean isOp) {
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

    /** 已有冷却与新冷却取较晚者（召唤不能把阵亡冷却缩短）。 */
    public static long extendCooldown(long currentUntil, long nowMs, int seconds) {
        return Math.max(currentUntil, cooldownUntil(nowMs, seconds));
    }

    public static long cooldownLeftMs(long untilMs, long nowMs) {
        return Math.max(0L, untilMs - nowMs);
    }

    /** 阵亡是否计入：pvpOnly 时只有被其他玩家击杀才算。 */
    public static boolean deathCounts(boolean pvpOnly, boolean killedByOtherPlayer) {
        return !pvpOnly || killedByOtherPlayer;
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

    /** 召唤点：玩家水平前方、盒近边离玩家 ≥ SUMMON_AHEAD 的盒最小角（x,z），返回 {minX, minZ}。 */
    public static int[] summonCorner(double px, double pz, double lookX, double lookZ, int sizeX, int sizeZ) {
        double len = Math.sqrt(lookX * lookX + lookZ * lookZ);
        double dx = len < 1e-6 ? 0.0 : lookX / len;
        double dz = len < 1e-6 ? 1.0 : lookZ / len;
        // 盒在视线方向上的半支撑长度：斜向时按对角计，保证盒近边离玩家 ≥ SUMMON_AHEAD
        double half = (Math.abs(dx) * sizeX + Math.abs(dz) * sizeZ) * 0.5;
        double cx = px + dx * (SUMMON_AHEAD + half);
        double cz = pz + dz * (SUMMON_AHEAD + half);
        return new int[]{(int) Math.floor(cx - sizeX / 2.0), (int) Math.floor(cz - sizeZ / 2.0)};
    }
}
