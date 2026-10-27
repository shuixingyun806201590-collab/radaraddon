package com.yourname.radaraddon.vehicle.ladder;

/**
 * The boarding ladder's shape as a function of its platform height (BL-1), shared by the collision parts (server and
 * client), the renderer's part poses and the tests. Pure maths, no Minecraft types.
 * <p>
 * Model frame = the art's (art/boarding-ladder-20261026, build.py): X toward the aircraft (the entity's facing), Y up,
 * Z across, origin on the ground at the cart centre. The platform deck top is at height h (1-3 blocks); the eight
 * telescopic stages and two rear stays follow build.py's pose(h) exactly, so what is walked on is what is drawn.
 * <p>
 * Collision cells are small boxes {cx, y0, cz, hx, hz, height, kind} in the model frame: the cart body, the entrance
 * tread, seven treads, the platform deck and its side rails. A rotated cell's world box is the axis box round the turned
 * rectangle, so cells stay small (at most 0.5 across) and the stair keeps its shape at any heading.
 */
public final class BoardingLadderGeometry {
    public static final double MIN_H = 1, MAX_H = 3;
    /** Platform rise rate (blocks per tick): the art's 4 s for 1 -> 3 blocks. */
    public static final double RATE = .025;
    /** build.py: stage rise at rest (per stage), run per rise, the lowest stage's x, the platform's reference x. */
    static final double RISE0 = .5 / 8, RUN = .5, ORIGIN_X = -.875, XT = ORIGIN_X + .5 * RUN;
    /** Rear stays: their foot on the cart (x, y, |z|), the bare sleeve length. */
    static final double STAY_X = .96, STAY_Y = .44, STAY_Z = .37, SLEEVE = .94;
    /** Support feet lift while rolling (art `rolling`), wheel radius. */
    public static final double FOOT_LIFT = .16, WHEEL_R = .1875;

    public static final int CART = 0, TREAD = 1, RAIL = 2;
    static final double[] CART_X = {-.9375, -.4375, .0625, .5625, .9375}, CART_Z = {-.5, 0, .5};
    static final double[] TREAD_Z = {-.375, -.125, .125, .375};
    /** Cells: 15 cart, 4 entrance, 7 x 4 treads, 2 x 4 platform, 2 x 3 rails. */
    public static final int CELLS = 15 + 4 + 28 + 8 + 6;
    /** Fields of one cell. */
    public static final int CX = 0, Y0 = 1, CZ = 2, HX = 3, HZ = 4, HEIGHT = 5, KIND = 6, FIELDS = 7;

    private BoardingLadderGeometry() {}

    public static double clampHeight(double h) { return Math.max(MIN_H, Math.min(MAX_H, Double.isFinite(h) ? h : MIN_H)); }

    /** Top of tread i (1-7) or of the platform (i = 8) at platform height h. */
    public static double stageTop(int i, double h) { return .5 + i * RISE0 + (h - 1) * i / 8; }

    /** Stage i's rise from its rest place (the art's rest is h = 1): {dx, dy}. */
    public static double[] stageMove(int i, double h) { return new double[]{(h - 1) * RUN * i / 8, (h - 1) * i / 8}; }

    /** Rear stay at height h: {angle about Z (rad, the art's rotation), sleeve run}. */
    public static double[] stay(double h) {
        double vx = XT + .35 + (h - 1) * RUN - STAY_X, vy = h - .09 - STAY_Y;
        return new double[]{-Math.atan2(vx, vy), Math.sqrt(vx * vx + vy * vy)};
    }

    /** Collision cells at platform height h, model frame, CELLS x FIELDS. */
    public static double[][] cells(double h) {
        h = clampHeight(h);
        double[][] out = new double[CELLS][];
        int n = 0;
        for (double x : CART_X) for (double z : CART_Z) out[n++] = cell(x, .125, z, .25, .25, .3125, CART);
        for (double z : TREAD_Z) out[n++] = cell(-.9375, .375, z, .1875, .125, .125, TREAD);   // the entrance tread on the cart
        for (int i = 1; i <= 7; i++) {
            double top = stageTop(i, h), x = ORIGIN_X + i * RISE0 * RUN + stageMove(i, h)[0] - .0625;
            for (double z : TREAD_Z) out[n++] = cell(x, top - .125, z, .15625, .125, .125, TREAD);
        }
        double shift = (h - 1) * RUN;
        for (double x : new double[]{-.625, -.25}) for (double z : TREAD_Z) out[n++] = cell(x + shift, h - .125, z, .1875, .125, .125, TREAD);   // the deck
        for (double z : new double[]{-.5, .5}) for (double x : new double[]{-.6875, -.4375, -.1875}) out[n++] = cell(x + shift, h, z, .125, .0625, .75, RAIL);
        return out;
    }

    private static double[] cell(double cx, double y0, double cz, double hx, double hz, double height, int kind) {
        return new double[]{cx, y0, cz, hx, hz, height, kind};
    }

    /**
     * World box of a model-frame cell for an entity at (x, y, z) facing yaw (Minecraft degrees): {minX, minY, minZ, maxX,
     * maxY, maxZ}. The model's +X is the entity's facing (-sin yaw, 0, cos yaw).
     */
    public static double[] worldBox(double[] c, double x, double y, double z, double yaw) {
        double t = Math.toRadians(-(yaw + 90)), cs = Math.cos(t), sn = Math.sin(t);
        double wx = x + c[CX] * cs + c[CZ] * sn, wz = z - c[CX] * sn + c[CZ] * cs;
        double ex = Math.abs(cs) * c[HX] + Math.abs(sn) * c[HZ], ez = Math.abs(sn) * c[HX] + Math.abs(cs) * c[HZ];
        return new double[]{wx - ex, y + c[Y0], wz - ez, wx + ex, y + c[Y0] + c[HEIGHT], wz + ez};
    }

    /** A model-frame point (a forward, b up, c across) in the world: {x, y, z}. */
    public static double[] world(double a, double b, double c, double x, double y, double z, double yaw) {
        double t = Math.toRadians(-(yaw + 90)), cs = Math.cos(t), sn = Math.sin(t);
        return new double[]{x + a * cs + c * sn, y + b, z - a * sn + c * cs};
    }

    /**
     * The ladder's yaw as the client receives it (BL-3; user 10-27 "稍微蹭到两侧就会让视角抽搐 或者玩家位置回弹"): entity
     * packets carry yaw as a byte, floor(yaw * 256 / 360). The server re-checks every player move against its own cells
     * (ServerGamePacketListenerImpl.isPlayerCollidingWithAnythingNew, 1e-5 tolerance) and pulls the player back on any
     * new overlap; with the server at, say, 37.3 degrees and the client at 36.56, the cells sat up to ~0.01 block apart, so
     * brushing a tread or rail edge, or stepping onto the next tread, rubber-banded the player. The server keeps the yaw on
     * this grid (in [-180, 180), one byte) so both sides build the very same boxes.
     */
    public static float netYaw(float yaw) {
        float w = yaw % 360f;
        if (w >= 180f) w -= 360f;
        if (w < -180f) w += 360f;
        int k = Math.round(w * 256f / 360f);
        if (k >= 128) k -= 256;
        return k * 360f / 256f;
    }

    /**
     * A position on the 1/4096-block grid the entity move packets decode to (VecDeltaCodec: round(v * 4096) / 4096): the
     * server keeps the ladder there so the client's decoded position equals it exactly (BL-3, see netYaw). Up rounds up
     * (y: never into the surface the ladder stands on).
     */
    public static double netPos(double v, boolean up) {
        if (!Double.isFinite(v)) return v;
        return (up ? Math.ceil(v * 4096 - 1e-6) : Math.round(v * 4096)) / 4096.0;
    }

    /** Cells 0-18 (cart and the entrance tread on it): a click there grabs or folds the ladder, not a height step. */
    public static final int GRIP_CELLS = 15 + 4;
    /** Ticks a player's further clicks on the same ladder are ignored (the use key repeats every 4 ticks while held). */
    public static final int CLICK_GAP = 8;

    public static boolean grip(int cell) { return cell >= 0 && cell < GRIP_CELLS; }

    /** The next height a plain click asks for: up by half a block, back to the bottom after the top. */
    public static double nextStep(double target) {
        double next = Math.floor(target * 2 + 1e-6) / 2 + .5;
        return next > MAX_H + 1e-6 ? MIN_H : next;
    }

    /** The platform deck's front edge (toward the aircraft) at height h, model x. */
    public static double frontX(double h) { return -.0625 + (clampHeight(h) - 1) * RUN; }

    /** Docking probe: a sill is looked for this far ahead of the deck's front edge, within SILL of the candidate height, with HEADROOM clear above it. */
    public static final double PROBE_AHEAD = .3, SILL = .3, HEADROOM = 1.5, PROBE_STEP = .125;

    /** Candidate platform heights the dock probe tries, highest first (a door above a wing wins). */
    public static double[] probeHeights() {
        int n = (int) Math.round((MAX_H - MIN_H) / PROBE_STEP) + 1;
        double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = MAX_H - i * PROBE_STEP;
        return out;
    }

    /** A surface found at height top (above the ladder's ground) for candidate h: the platform height to dock at, or NaN. */
    public static double dockHeight(double candidate, double top) {
        if (!Double.isFinite(top) || Math.abs(top - candidate) > SILL) return Double.NaN;
        return clampHeight(top);
    }

    /** The art's moving nodes (vehicle_models/boarding_ladder.json), in the order of rig()'s moves. */
    public static final String[] RIG = {"stage_1", "stage_2", "stage_3", "stage_4", "stage_5", "stage_6", "stage_7", "stage_8",
            "stay_-1", "stay_mid_-1", "stay_inner_-1", "stay_1", "stay_mid_1", "stay_inner_1",
            "wheel_0", "wheel_1", "wheel_2", "wheel_3", "foot_0", "foot_1", "foot_2", "foot_3"};

    /**
     * Each RIG node's move from the art's rest pose (h = 1, feet down) as {dx, dy, dz, rotZ degrees}: the stages slide out,
     * the stays swing about their foot and their inner sleeves run out along the stay (in the stay's own rest direction: the
     * renderer applies them inside the stay's turn), the wheels turn by wheel radians, the feet lift by feet.
     */
    public static float[] rig(double h, double feet, double wheel) {
        h = clampHeight(h);
        float[] m = new float[RIG.length * 4];
        for (int i = 1; i <= 8; i++) {
            double[] d = stageMove(i, h);
            m[4 * (i - 1)] = (float) d[0];
            m[4 * (i - 1) + 1] = (float) d[1];
        }
        double[] rest = stay(MIN_H), now = stay(h);
        double run = now[1] - rest[1], ux = -Math.sin(rest[0]), uy = Math.cos(rest[0]);
        for (int s = 0; s < 2; s++) {
            int o = 4 * (8 + 3 * s);
            m[o + 3] = (float) Math.toDegrees(now[0] - rest[0]);
            m[o + 4] = (float) (ux * run / 2);
            m[o + 5] = (float) (uy * run / 2);
            m[o + 8] = (float) (ux * run);
            m[o + 9] = (float) (uy * run);
        }
        for (int w = 0; w < 4; w++) m[4 * (14 + w) + 3] = (float) Math.toDegrees(wheel);
        for (int f = 0; f < 4; f++) m[4 * (18 + f) + 1] = (float) feet;
        return m;
    }
}
