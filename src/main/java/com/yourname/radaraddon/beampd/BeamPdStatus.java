package com.yourname.radaraddon.beampd;

/** LZ-1 panel result codes, sources and the menu data layout (ContainerData: every value fits a short). Pure Java. */
public final class BeamPdStatus {
    private BeamPdStatus() {}

    public static final int R_NONE = 0, R_KILLED = 1, R_NO_TARGET = 2, R_NO_POWER = 3, R_LASING = 4, R_FRIENDLY = 5,
            R_OUT_OF_REACH = 6, R_BLOCKED = 7, R_MODE = 8, R_LOST = 9, R_MOB = 10;
    private static final String[] RESULT = {"—", "已击毁", "无有效目标", "电量不足", "照射中", "IFF 友方·不打", "超出射程",
            "视线被挡", "当前模式不允许", "目标丢失", "灼烧生物"};
    public static final int S_NONE = 0, S_AUTO = 1, S_ECS = 2, S_REDSTONE = 3;
    private static final String[] SOURCE = {"—", "自主", "ECS", "红石"};
    private static final String[] PHASE = {"收拢", "开门", "待射", "照射", "关门"};

    public static final int D_ENERGY_K = 0, D_CAP_K = 1, D_DRAW_S = 2, D_PHASE = 3, D_MODE = 4, D_MOBS = 5, D_LEASED = 6,
            D_ECS_DX = 7, D_ECS_DY = 8, D_ECS_DZ = 9, D_LEASE_LEFT = 10, D_WEATHER = 11, D_RESULT = 12, D_SOURCE = 13,
            D_TGT_DIST = 14, D_TGT_BRG10 = 15, D_YAW10 = 16, D_PITCH10 = 17, D_KILLS = 18, D_DOSE_PCT = 19, D_POWERED = 20,
            DATA_COUNT = 21;

    /** Menu button ids: 0..3 = SeaRamMode codes, 4 = toggle "also burn mobs". */
    public static final int BTN_MOBS = 4;

    public static String resultLabel(int c) { return c >= 0 && c < RESULT.length ? RESULT[c] : "?"; }

    public static String sourceLabel(int c) { return c >= 0 && c < SOURCE.length ? SOURCE[c] : "?"; }

    public static String phaseLabel(int c) { return c >= 0 && c < PHASE.length ? PHASE[c] : "?"; }

    /** Weather label for a factor percentage. */
    public static String weatherLabel(int pct) {
        return pct >= 100 ? "晴" : pct >= 50 ? "雨" : "雷暴";
    }

    public static int s16(long v) { return (int) Math.max(-32000, Math.min(32000, v)); }
}
