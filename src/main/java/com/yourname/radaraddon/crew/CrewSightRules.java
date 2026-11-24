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

    // ------------------------------------------------------------------ user 11-19: the gunner's third person, a mainstream
    // arcade tank camera ("至少你得给我整成主流的坦克游戏的第三人称": War Thunder / World of Tanks) - orbiting the whole vehicle

    /** Gunner camera: its default distance for a hull {@code longest} blocks across (horizontally): 1.8 x + 4, 6..30. */
    public static double gunnerCamBase(double longest) {
        double l = Double.isFinite(longest) && longest > 0 ? longest : 5;
        return Math.max(GUNNER_CAM_MIN, Math.min(GUNNER_CAM_MAX, 1.8 * l + 4));
    }

    public static final double GUNNER_CAM_MIN = 6, GUNNER_CAM_MAX = 30;
    /** The pivot above the turret roof (the hull's top without a turret), blocks. */
    public static final double GUNNER_PIVOT_UP = 1.0;
    /** Gunner camera pitch limits (Minecraft sign, positive = looking down): 25 deg up .. 40 deg down. */
    public static final double GUNNER_PITCH_UP = -25, GUNNER_PITCH_DOWN = 40;
    /** The wheel's zoom: a factor on the default distance, 0.6 .. 1.8 in steps of 0.1 (1 = default). */
    public static final double GUNNER_ZOOM_MIN = 0.6, GUNNER_ZOOM_MAX = 1.8, GUNNER_ZOOM_STEP = 0.1;
    /** Pull-in: stop this short of a hit, never nearer the pivot than {@link #GUNNER_CAM_NEAREST}. */
    public static final double GUNNER_CAM_NEAREST = 3.0, GUNNER_CAM_CLIP = 0.3;
    /** Springs (s): the pivot's sideways / vertical follow, the distance after a wheel step. */
    public static final double GUNNER_PIVOT_TAU = 0.08, GUNNER_PIVOT_TAU_Y = 0.15, GUNNER_ZOOM_TAU = 0.15;

    /** The gunner camera's look pitch: the mouse's, clamped (NaN -> level). */
    public static double gunnerPitch(double pitch) {
        if (!Double.isFinite(pitch)) return 0;
        return Math.max(GUNNER_PITCH_UP, Math.min(GUNNER_PITCH_DOWN, pitch));
    }

    /** The wheel moved {@code notches} (up = positive = closer): the new zoom factor, on the 0.1 grid, clamped. */
    public static double gunnerZoom(double zoom, int notches) {
        double z = Double.isFinite(zoom) ? zoom : 1;
        z = Math.round((z - notches * GUNNER_ZOOM_STEP) * 10) / 10.0;
        return Math.max(GUNNER_ZOOM_MIN, Math.min(GUNNER_ZOOM_MAX, z));
    }

    /**
     * The gunner camera's position: {@code pivot} - look * {@code dist} + up * {@link #GUNNER_CAM_RISE} * {@code dist} - it orbits
     * the pivot looking along {@code look} (unit) from a little above that line, so the vehicle sits in the lower middle of the
     * screen and the screen centre (the aim) passes over it to the horizon.
     */
    public static double[] gunnerCam(double[] pivot, double[] look, double dist) {
        return orbitCam(pivot, look, dist, GUNNER_CAM_RISE);
    }

    // ------------------------------------------------------------------ user 11-24 (third person per seat, "车长可以这样，炮手和
    // 驾驶员也能拥有一个比较固定的视野"): commander = free orbit; gunner = locked to the turret (behind / above it, lower and
    // nearer than the commander's), the mouse only gives the wanted direction; driver and every other seat = fixed on the hull at
    // the seat's hatch, looking forward, the head free within +-60 / +-30 deg and coming back when the mouse rests

    public static final int CAM_ORBIT = 0, CAM_TURRET = 1, CAM_HULL = 2;

    /** The third-person camera for a seat role ({@link CrewSeatAssign} ROLE_*). */
    public static int seatCam(int role) {
        return role == CrewSeatAssign.ROLE_COMMANDER ? CAM_ORBIT : role == CrewSeatAssign.ROLE_GUNNER ? CAM_TURRET : CAM_HULL;
    }

    /** Turret camera: its distance as a share of the commander's default, its rise (share of the distance), the pivot over the roof. */
    public static final double TURRET_CAM_SHARE = 0.55, TURRET_CAM_RISE = 0.22, TURRET_PIVOT_UP = 0.4;
    /** Hull camera: the hatch's height over the hull top (blocks); the head's turn limits (deg); rest before it comes back (s); its spring (s). */
    public static final double HATCH_UP = 0.35, HEAD_YAW = 60, HEAD_PITCH = 30, HEAD_IDLE = 0.6, HEAD_TAU = 0.25;

    /** An angle in degrees wrapped to -180..180. */
    public static double wrap180(double a) {
        if (!Double.isFinite(a)) return 0;
        double r = a % 360;
        if (r >= 180) r -= 360;
        if (r < -180) r += 360;
        return r;
    }

    /** The head's turn from the hull: {@code off} (deg, wrapped) held to +-{@code lim}. */
    public static double headClamp(double off, double lim) {
        double o = wrap180(off);
        return Math.max(-lim, Math.min(lim, o));
    }

    /** The head's turn after {@code dt} s with the mouse resting {@code idle} s: unchanged before {@link #HEAD_IDLE}, then back towards 0. */
    public static double headReturn(double off, double idle, double dt) {
        if (!Double.isFinite(off)) return 0;
        if (!(idle >= HEAD_IDLE)) return off;
        return follow(off, 0, dt, HEAD_TAU);
    }

    /** {@link #gunnerCam} with its own rise (share of the distance). */
    public static double[] orbitCam(double[] pivot, double[] look, double dist, double rise) {
        return new double[]{pivot[0] - look[0] * dist, pivot[1] - look[1] * dist + rise * dist, pivot[2] - look[2] * dist};
    }

    /**
     * The camera's rise over the orbit line, as a share of the distance. User 11-24 (answer to card 8.2: "车在画面里压低，约画面下方
     * 1/3，前方视野更大，接近战雷"): 0.35 - at the default 70 deg FOV the pivot sits ~3/4 down the screen (0.2 put it at ~0.64).
     */
    public static final double GUNNER_CAM_RISE = 0.35;

    /** How far from the pivot the camera stays (along the line to it, {@code dist} long) when that line meets something {@code hit} out (NaN: clear). */
    public static double gunnerPullIn(double dist, double hit) {
        double d = Double.isNaN(hit) ? dist : Math.min(dist, hit - GUNNER_CAM_CLIP);
        return Math.max(Math.min(dist, GUNNER_CAM_NEAREST), d);
    }

    /** One spring step towards {@code target} (no overshoot); NaN start = jump there. */
    public static double follow(double prev, double target, double dt, double tau) {
        if (!Double.isFinite(prev) || !(tau > 0)) return target;
        if (!(dt > 0)) return prev;
        return prev + (target - prev) * (1 - Math.exp(-dt / tau));
    }

    /** Reload arc default: one load cycle (ticks) before one was seen - the CREW-L1 autoloader's ~7 s. */
    public static final double RELOAD_DEFAULT = 140;

    /**
     * The reload arc around the third-person reticle, 0..1: full when loaded; empty with nothing to load ({@code reason} no
     * ammo / no HE / magazine empty); else the time since the gun was emptied over one load cycle, short of full until loaded.
     */
    public static double reloadArc(boolean loaded, int reason, double sinceTicks, double cycleTicks) {
        if (loaded) return 1;
        if (reason == CrewGunRules.R_NO_AMMO || reason == CrewGunRules.R_NO_HE || reason == CrewGunRules.R_MAG_EMPTY) return 0;
        double c = Double.isFinite(cycleTicks) && cycleTicks > 0 ? cycleTicks : RELOAD_DEFAULT;
        if (!(sinceTicks > 0)) return 0;
        return Math.min(0.97, sinceTicks / c);
    }

    /** A load cycle seen to take {@code observed} ticks (fired -> loaded): the next arc's cycle; out of 20..1200 keeps {@code prev}. */
    public static double learnReload(double prev, double observed) {
        return observed >= 20 && observed <= 1200 ? observed : prev;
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

    // ------------------------------------------------------------------ user 11-24: War Thunder's two marks in third person -
    // a fixed centre cross (where we want to hit) and a ring where the barrel really goes (moves with the gun)

    /** Status age (client ticks) that turns third-person control on, and how long it holds once on (a lagging server). */
    public static final long THIRD_FRESH = 20, THIRD_HOLD = 100;

    /** User 11-24: the gun status is fresh enough for third-person control - {@link #THIRD_FRESH} to start, {@link #THIRD_HOLD} to stay. */
    public static boolean thirdFresh(long ageTicks, boolean on) {
        return ageTicks <= (on ? THIRD_HOLD : THIRD_FRESH);           // negative: the server's time sync set the clock back - fresh
    }

    /**
     * User 11-24 (third person: "未对准不用文字说明，两个圈没重合一看就知道"): a reason worth a word on the bottom line - not
     * none, laying (the two marks show it) or reloading / autoloading (the centre circle shows it).
     */
    public static boolean thirdReasonShown(int reason) {
        return reason != CrewGunRules.R_NONE && reason != CrewGunRules.R_LAYING && reason != CrewGunRules.R_RELOADING
                && reason != CrewGunRules.R_AUTOLOAD;
    }

    /** The barrel ring counts as on the centre cross within this many GUI px. */
    public static final double MARK_ON_PX = 2.5;

    /** The barrel ring (screen {@code px, py}) sits on the centre cross ({@code cx, cy}): the gun is on the wanted point. */
    public static boolean markOn(double px, double py, double cx, double cy) {
        return Double.isFinite(px) && Double.isFinite(py) && Math.hypot(px - cx, py - cy) <= MARK_ON_PX;
    }

    /**
     * Where to draw the barrel ring: on screen {@code {x, y, 0}}; off screen or behind the camera ({@code depth <= 0}) pinned to the
     * screen's edge ({@code margin} in) on the line from the centre towards it, {@code {x, y, 1}} (an edge caret). Behind the camera
     * the caller passes the point mirrored in front of it (same side), so x, y already point the right way; straight behind
     * goes under the reticle. Null for non-finite input.
     */
    public static double[] markEdge(double x, double y, double depth, int w, int h, double margin) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(depth)) return null;
        double cx = w / 2.0, cy = h / 2.0;
        boolean behind = depth <= 1e-3;
        if (!behind && x >= margin && y >= margin && x <= w - margin && y <= h - margin) return new double[]{x, y, 0};
        double dx = x - cx, dy = y - cy;
        if (behind && Math.abs(dx) < 1e-6 && Math.abs(dy) < 1e-6) dy = 1;   // straight behind: under the reticle
        double hx = cx - margin, hy = cy - margin;
        double k = Math.min(Math.abs(dx) > 1e-9 ? hx / Math.abs(dx) : Double.POSITIVE_INFINITY, Math.abs(dy) > 1e-9 ? hy / Math.abs(dy) : Double.POSITIVE_INFINITY);
        if (!Double.isFinite(k)) return null;
        return new double[]{cx + dx * k, cy + dy * k, 1};
    }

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
