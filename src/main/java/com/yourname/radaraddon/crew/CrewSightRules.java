package com.yourname.radaraddon.crew;

/**
 * User 11-19 (in-game M1 sight on a turret: "有很强的割裂感，炮镜和炮不像是同轴的 ... 这个炮镜效果也不行"; "第三人称也支持开炮"):
 * the crew sight's look and the gunner's third-person control, written down. Pure (no Minecraft): what the sight hides, the
 * gun-bore mark (where the round would land now vs the reticle), the round field's edge, and when third person lays the gun.
 * Top-level.
 */
public final class CrewSightRules {
    private CrewSightRules() {}

    /** The bore mark shows when the gun's aim is off the reticle by more than this (deg): mouse aim while the gun still turns. */
    public static final double BORE_MARK_DEG = 0.3;
    /** The round field's dark rim: the outer fraction of the radius that darkens towards the edge. */
    public static final double RIM = 0.07;
    /** Darkest the rim gets just inside the edge (alpha 0..1). */
    public static final double RIM_DARK = 0.55;
    /** Third person: the screen centre's ray reaches this far (blocks); nothing hit = the point at this distance. */
    public static final double THIRD_RAY = 512;

    /**
     * Item 2: in an open sight this client does not draw its own gun, its own turret's turning part or the turret's live
     * blocks (they would fill the optics). Nothing is hidden with the sight closed.
     */
    public static boolean hides(boolean sightOpen, boolean ownGun, boolean ownTurretPart, boolean ownLiveCell) {
        return sightOpen && (ownGun || ownTurretPart || ownLiveCell);
    }

    /** Item 3: the bore mark is drawn when the gun's aim is off the reticle by more than {@link #BORE_MARK_DEG}, or laid (it then sits on the reticle). */
    public static boolean boreMark(double offDeg, boolean laid) {
        return laid || Double.isFinite(offDeg) && offDeg > BORE_MARK_DEG;
    }

    /**
     * The bore's offset from the line of sight when the server last reported the gun laid ({@code ba} the barrel's, {@code fa}
     * the line of sight's MC angles {yaw, pitch down}, deg): {yaw (wrapped to ±180), pitch}. Superelevation, the eye's
     * parallax at the range and any lead are in it.
     */
    public static double[] laidOffset(double[] ba, double[] fa) {
        if (ba == null || fa == null) return null;
        double dy = ((ba[0] - fa[0]) % 360 + 540) % 360 - 180;
        return new double[]{dy, ba[1] - fa[1]};
    }

    /** The line of sight must have held still this long (ticks) before a "laid" status may set the laid offset. */
    public static final int LAID_STEADY = 10;
    /** Turning the line of sight by more than this (deg) between two frames restarts {@link #LAID_STEADY}. */
    public static final double STEADY_DEG = 0.05;

    /**
     * Container run 11-19: the status comes every 5 ticks, so right after a mouse move it can still say "laid" while the gun
     * has not yet followed - taking the offset then put the mark on the reticle with the gun 10 deg away. The offset is taken
     * only when laid AND the line of sight has held still for {@link #LAID_STEADY} ticks.
     */
    public static boolean takeLaidOffset(boolean laid, long steadyTicks) {
        return laid && steadyTicks >= LAID_STEADY;
    }

    /** Where the round would go now: the barrel's angles less the laid offset (laid again = the line of sight). */    /** Where the round would go now: the barrel's angles less the laid offset (laid again = the line of sight). */
    public static double[] markAngles(double[] ba, double[] off) {
        return ba == null || off == null ? null : new double[]{ba[0] - off[0], ba[1] - off[1]};
    }

    /** The sight's load line: loaded, loading (a real cycle / the crew loader at work), or not loaded. */
    public static final int LOAD_LOADED = 0, LOAD_LOADING = 1, LOAD_EMPTY = 2;

    /**
     * User 11-19 ("装填中" with nothing being loaded): "loading" only while a load really runs - the carousel's cycle
     * ({@link CrewGunRules#R_AUTOLOAD}) or the crew loader ({@link CrewGunRules#R_RELOADING}); otherwise "not loaded".
     */
    public static int loadLine(boolean loaded, int reason) {
        if (loaded) return LOAD_LOADED;
        return reason == CrewGunRules.R_AUTOLOAD || reason == CrewGunRules.R_RELOADING ? LOAD_LOADING : LOAD_EMPTY;
    }

    /** The lang key of {@link #loadLine}. */
    public static String loadKey(int line) {
        return line == LOAD_LOADED ? "crew.radaraddon.gun_hud_loaded" : line == LOAD_LOADING ? "crew.radaraddon.gun_hud_loading" : "crew.radaraddon.gun_hud_unloaded";
    }

    /**
     * Third person (user 11-19 "标记看不清"): the aim circle / bore marker grow with the camera's distance from the gunner
     * (GUI scale: 1 at 4 blocks, up to 2.5), so they stay clear however far the vehicle camera sits.
     */
    public static double markScale(double camDist) {
        if (!Double.isFinite(camDist)) return 1;
        return Math.max(1, Math.min(2.5, camDist / 4.0));
    }

    /** Angle between two directions (deg, 0..180); NaN for a zero vector. */
    public static double angleDeg(double[] a, double[] b) {
        double la = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]), lb = Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]);
        if (!(la > 1e-12) || !(lb > 1e-12)) return Double.NaN;
        double d = (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (la * lb);
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, d))));
    }

    /**
     * Item 3: the round field's mask - how dark (alpha 0..1) a point is at {@code r} (its distance from the centre over the
     * field's radius): clear inside, a smooth dark rim over the outer {@link #RIM} up to {@link #RIM_DARK}, then black past the
     * edge, the edge blended over {@code soft} (a radius fraction: about one screen pixel) so the circle is not stair-stepped.
     * Rises with {@code r}; 0 at the centre, 1 well outside.
     */
    public static double maskAlpha(double r, double soft) {
        if (!Double.isFinite(r)) return 1;
        double s = Math.max(1e-6, soft);
        double rimIn = 1 - RIM;
        double a = 0;
        if (r > rimIn) {
            double u = Math.min(1, (r - rimIn) / RIM);
            a = RIM_DARK * u * u * (3 - 2 * u);                      // smoothstep: no ring at the rim's inner edge
        }
        double e = (r - (1 - s / 2)) / s;                             // the edge: RIM_DARK -> 1 across one pixel
        if (e > 0) a = a + (1 - a) * Math.min(1, e);
        return Math.max(0, Math.min(1, a));
    }

    /**
     * "第三人称也支持开炮": the seated gunner lays and fires from a third-person view (sight closed) - in a crew seat, the sight
     * closed, no screen open, a detached (third-person) camera, and the gun ours to lay (GUN or IDLE with the sight flag, as
     * the sight's own opening rule). Leaving the seat or opening any screen stops it.
     */
    public static boolean thirdPerson(boolean seated, boolean sightOpen, boolean screenOpen, boolean detached, int state, boolean sightFlag) {
        return seated && !sightOpen && !screenOpen && detached && sightFlag && (state == CrewGunRules.GUN || state == CrewGunRules.IDLE);
    }

    /** Third person: the bore marker is drawn when the barrel's line falls on the screen (in front of the camera). */
    public static boolean onScreen(double depth, double x, double y, int w, int h) {
        return depth > 1e-3 && Double.isFinite(x) && Double.isFinite(y) && x >= 0 && y >= 0 && x <= w && y <= h;
    }

    // ------------------------------------------------------------------ user 11-19: the gunner's third-person camera ("像战雷")

    /** Gunner camera: how far the camera sits behind the pivot for a turret {@code size} blocks across (5 small .. 9 big). */
    public static double gunnerCamDistance(double size) {
        double s = Double.isFinite(size) ? size : 3;
        return Math.max(GUNNER_CAM_MIN, Math.min(GUNNER_CAM_MAX, GUNNER_CAM_MIN + 0.4 * (s - 3)));
    }

    public static final double GUNNER_CAM_MIN = 5, GUNNER_CAM_MAX = 9;
    /** Above the pivot the camera sits (blocks, world up) and the pivot above the turret's gun line (blocks). */
    public static final double GUNNER_CAM_UP = 1.3, GUNNER_PIVOT_UP = 1.2;
    /** Gunner camera pitch limits (Minecraft sign, positive = looking down): up to 35 deg up, down to 20 deg - no bird's-eye view. */
    public static final double GUNNER_PITCH_UP = -35, GUNNER_PITCH_DOWN = 20;
    /** Nearest the pull-in brings the camera to the pivot (blocks). */
    public static final double GUNNER_CAM_NEAREST = 1.0;
    /** Pivot spring time constant (s): hull bumps are smoothed out of the view, the mouse direction is not. */
    public static final double GUNNER_PIVOT_TAU = 0.12;

    /** The gunner camera's look pitch: the mouse's, clamped (NaN -> level). */
    public static double gunnerPitch(double pitch) {
        if (!Double.isFinite(pitch)) return 0;
        return Math.max(GUNNER_PITCH_UP, Math.min(GUNNER_PITCH_DOWN, pitch));
    }

    /**
     * The gunner camera's position: {@code pivot} - look * {@code dist} + world up * {@link #GUNNER_CAM_UP}; the camera looks
     * along {@code look} (unit), past the vehicle - the vehicle sits in the lower part of the screen, not under the cross.
     */
    public static double[] gunnerCam(double[] pivot, double[] look, double dist) {
        return new double[]{pivot[0] - look[0] * dist, pivot[1] - look[1] * dist + GUNNER_CAM_UP, pivot[2] - look[2] * dist};
    }

    /** One spring step of the pivot towards where it should be (no overshoot); NaN start = jump there. */
    public static double follow(double prev, double target, double dt, double tau) {
        if (!Double.isFinite(prev) || !(tau > 0)) return target;
        if (!(dt > 0)) return prev;
        return prev + (target - prev) * (1 - Math.exp(-dt / tau));
    }

    /**
     * Third person (user 11-19 "超出俯仰限位，打不到" while looking slightly down): what is under the screen centre is not the
     * gun's target when it lies within {@link #NEAR_AIM} blocks of the gun or below the gun's depression limit (+0.5 deg) - the
     * gun then lays along the camera's line at full range instead.
     */
    public static boolean thirdAimFar(double distToGun, double elevDeg, double pitchMinDeg) {
        if (!(distToGun >= NEAR_AIM)) return true;
        return Double.isFinite(pitchMinDeg) && Double.isFinite(elevDeg) && elevDeg < pitchMinDeg - 0.5;
    }

    public static final double NEAR_AIM = 6;

    /**
     * User 11-19 ("炮弹没有命中黄色的圈，打高了"): the fire control's ballistics {muzzle b/t, gravity, drag, quadratic 0/1} -
     * the round in the breech when the probe read one ({@code probe} non-null), else the last read, else the gun's fixed spec.
     */
    public static double[] ballistics(double[] probe, double[] last, double[] spec) {
        if (valid(probe)) return probe;
        if (valid(last)) return last;
        return spec;
    }

    static boolean valid(double[] b) {
        return b != null && b.length == 4 && b[0] > 0.25 && Double.isFinite(b[0]) && Double.isFinite(b[1]) && Double.isFinite(b[2]) && b[2] >= 0;
    }

    /** Two ballistics differ enough to tell the fire control (and log) again. */
    public static boolean ballisticsChanged(double[] a, double[] b) {
        if (a == null || b == null) return a != b;
        return Math.abs(a[0] - b[0]) > 1e-3 || Math.abs(a[1] - b[1]) > 1e-5 || Math.abs(a[2] - b[2]) > 1e-6 || a[3] != b[3];
    }
}
