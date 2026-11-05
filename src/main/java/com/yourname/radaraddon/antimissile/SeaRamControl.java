package com.yourname.radaraddon.antimissile;

/**
 * RAM-1 SeaRAM rules with no Minecraft types (javac tests run them as-is): who may fire it in which mode, the ECS lease,
 * own-intercept gate, ammunition intake and the comparator level, plus the menu data layout and result codes.
 * <p>
 * Lease: every ECS scan that lists the turret renews it ({@link #LEASE_TICKS}, longer than the 40-tick idle scan); when it
 * runs out the turret falls back to its own mode (CiwsBlockEntity.notifyEcs works the same way with a 40-tick beat).
 */
public final class SeaRamControl {
    private SeaRamControl() {}

    /** ECS lease length (ticks). The console scans every 5 ticks with threats, every 40 idle. */
    public static final int LEASE_TICKS = 60;
    /** Own-intercept search cadence (ticks), same as the ECS threat scan; at most one round per cooldown. */
    public static final int AUTO_SCAN_TICKS = 5;

    // Last result codes (menu data, append only).
    public static final int R_NONE = 0, R_LAUNCHED = 1, R_NO_TARGET = 2, R_NO_AMMO = 3, R_COOLDOWN = 4, R_FRIENDLY = 5,
            R_OUT_OF_REACH = 6, R_FAILED = 7, R_MODE = 8, R_HOLD = 9;
    private static final String[] RESULT = {"—", "已发射", "无有效目标", "弹仓空", "冷却中", "IFF 友方弹药·拒射", "超出射程",
            "发射失败", "当前模式不允许", "等待上一发结果"};

    // Shot source codes.
    public static final int S_NONE = 0, S_AUTO = 1, S_ECS = 2, S_REDSTONE = 3;
    private static final String[] SOURCE = {"—", "自主", "ECS", "红石"};

    // Menu data slots (ContainerData sends 16-bit values: everything here stays inside a short).
    public static final int D_AMMO = 0, D_COOLDOWN = 1, D_YAW10 = 2, D_PITCH10 = 3, D_MODE = 4, D_LEASED = 5,
            D_ECS_DX = 6, D_ECS_DY = 7, D_ECS_DZ = 8, D_RESULT = 9, D_SHOT_AGE = 10, D_TGT_DIST = 11, D_TGT_BRG10 = 12,
            D_LEASE_LEFT = 13, D_SOURCE = 14, D_POWERED = 15, DATA_COUNT = 16;

    public static String resultLabel(int code) {
        return code >= 0 && code < RESULT.length ? RESULT[code] : "?";
    }

    public static String sourceLabel(int code) {
        return code >= 0 && code < SOURCE.length ? SOURCE[code] : "?";
    }

    /** ECS may list and fire the turret in these modes. */
    public static boolean ecsAccepts(SeaRamMode mode) {
        return mode == SeaRamMode.AUTO || mode == SeaRamMode.ECS;
    }

    public static boolean leased(long now, long leaseUntil) {
        return now < leaseUntil;
    }

    /** Own intercepts: AUTO only, and only while no ECS station holds the lease. */
    public static boolean autonomous(SeaRamMode mode, boolean leased) {
        return mode == SeaRamMode.AUTO && !leased;
    }

    /** A redstone rising edge fires in REDSTONE, and in AUTO while no ECS station holds the lease. */
    public static boolean redstoneFires(SeaRamMode mode, boolean leased) {
        return mode == SeaRamMode.REDSTONE || (mode == SeaRamMode.AUTO && !leased);
    }

    /** ECS fire command accepted: an ECS-capable mode (the lease itself is renewed by the same scan). */
    public static boolean ecsFires(SeaRamMode mode) {
        return ecsAccepts(mode);
    }

    /**
     * Own-intercept search this tick: cadence phase, a round loaded, not cooling. Shoot-look-shoot: while the previous
     * round is still flying at the same threat, the turret looks instead of firing again.
     */
    public static boolean autoSearchNow(long now, long phase, int ammo, int cooldown) {
        return ammo > 0 && cooldown <= 0 && Math.floorMod(now - phase, AUTO_SCAN_TICKS) == 0;
    }

    public static boolean holdForLastShot(boolean sameThreat, boolean lastInterceptorFlying) {
        return sameThreat && lastInterceptorFlying;
    }

    /** Rounds a feeder may put in now: only up to the eleven cells. */
    public static int accept(int ammo, int offered) {
        if (offered <= 0) return 0;
        return Math.max(0, Math.min(offered, SeaRamGeometry.CELLS - Math.max(0, ammo)));
    }

    /** Comparator level: 0 empty, 15 full, every round visible (1..11 → 1..15). */
    public static int comparator(int ammo) {
        if (ammo <= 0) return 0;
        if (ammo >= SeaRamGeometry.CELLS) return 15;
        return 1 + (ammo - 1) * 14 / (SeaRamGeometry.CELLS - 1);
    }

    /** Clamp to a ContainerData short. */
    public static int s16(long v) {
        return (int) Math.max(-32000, Math.min(32000, v));
    }

    /** Cell i (0..10, fired top-left first) still holds a round. */
    public static boolean cellLoaded(int cell, int ammo) {
        return cell >= SeaRamGeometry.CELLS - Math.max(0, Math.min(SeaRamGeometry.CELLS, ammo)) && cell < SeaRamGeometry.CELLS;
    }
}
