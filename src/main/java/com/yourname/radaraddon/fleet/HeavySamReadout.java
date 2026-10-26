package com.yourname.radaraddon.fleet;

/**
 * Text of the heavy ship-to-air (SM-6) fire-control panel (FCR-W1). Pure Java so the javac stub test can drive it; the
 * ship FCR (TrackingRadarScreen) and the airborne FCR (AirborneFcrScreen) both draw it through HeavySamPanel.
 *
 * <p>The intercept line uses {@link FleetRackKinds#etaSec} and {@link FleetRackKinds#envelope}: the same estimate and
 * the same max / minimum-safe-range test the FCR fire handler applies when the round is launched.
 */
public final class HeavySamReadout {
    public final String title;
    public final String range;
    public final String cells;
    public final String launch;
    public final String midcourse;
    public final String terminal;
    public final String illumination;
    public final String intercept;
    /** -1 no target, 0 in envelope, 1 beyond max range, 2 inside minimum safe range. */
    public final int envelope;
    public final float etaSec;

    private HeavySamReadout(String title, String range, String cells, String launch, String midcourse, String terminal,
                            String illumination, String intercept, int envelope, float etaSec) {
        this.title = title;
        this.range = range;
        this.cells = cells;
        this.launch = launch;
        this.midcourse = midcourse;
        this.terminal = terminal;
        this.illumination = illumination;
        this.intercept = intercept;
        this.envelope = envelope;
        this.etaSec = etaSec;
    }

    /**
     * @param targetRange blocks from the fire-control radar to the selected target; NaN or &lt;= 0 when none is selected.
     * @param fcrLocked   whether the fire-control radar holds a lock (mid-course data link source).
     */
    public static HeavySamReadout of(int kind, FleetCellState state, double targetRange, boolean fcrLocked) {
        if (state == null) state = FleetCellState.NONE;
        String name = FleetRackKinds.zhName(kind);
        String tag = FleetRackKinds.tag(kind);
        String title = (name != null ? name : "舰空导弹") + (tag != null ? "  " + tag : "");
        float max = FleetRackKinds.maxRange(kind);
        float min = FleetRackKinds.minRange(kind);
        String range = String.format("射程 %.1fkm  安全距 %.0fm", max / 1000f, min);
        String cells;
        if (!state.present()) {
            cells = "单元 --";
        } else if (state.launching()) {
            cells = String.format("单元 %d/%d  第%d单元发射中", state.loaded(), state.cells, state.pendingCell + 1);
        } else {
            cells = String.format("单元 %d/%d", state.loaded(), state.cells);
        }
        String launch;
        if (state.launching()) launch = "冷发射/出筒 " + state.launchPct + "%";
        else if (state.present() && state.loaded() == 0) launch = "冷发射/出筒 --  无弹";
        else launch = "冷发射/出筒 待发";
        String mid = "中制导 " + nz(FleetRackKinds.midGuidance(kind));
        String term = String.format("末制导 %s（≤%.0fm）", nz(FleetRackKinds.terminalGuidance(kind)),
                FleetRackKinds.TERMINAL_BLOCKS);
        String illum = "照射 " + (FleetRackKinds.needsIllumination(kind) ? "需要" : "不需要")
                + "  锁定 " + (fcrLocked ? "有" : "无") + "  在飞 " + state.inFlight;
        int env;
        float eta;
        String intercept;
        if (!(targetRange > 0) || Double.isInfinite(targetRange)) {
            env = -1;
            eta = Float.NaN;
            intercept = "拦截 --  无目标";
        } else {
            env = FleetRackKinds.envelope(max, min, targetRange);
            eta = FleetRackKinds.etaSec(kind, targetRange);
            String r = String.format("R %.1fkm", targetRange / 1000.0);
            intercept = switch (env) {
                case 0 -> String.format("拦截 T≈%.0fs  %s  包线内", eta, r);
                case 1 -> "拦截 --  " + r + "  超射程";
                default -> "拦截 --  " + r + "  近于安全距";
            };
        }
        return new HeavySamReadout(title, range, cells, launch, mid, term, illum, intercept, env, eta);
    }

    private static String nz(String s) {
        return s == null ? "--" : s;
    }
}
