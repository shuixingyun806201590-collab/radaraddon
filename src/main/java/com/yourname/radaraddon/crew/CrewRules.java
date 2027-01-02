package com.yourname.radaraddon.crew;

/**
 * CREW-P1: every number of the crew NPC system in one place (PL-020 Q3/Q4 recommendations; the user has not fixed them one by one,
 * changing a value means changing it here only). Pure: no Minecraft types, so the offline harness compiles it as is.
 */
public final class CrewRules {
    private CrewRules() {}

    /** Recruiting: one crew member per player every 30 s, at most 6 alive per player. */
    public static final long RECRUIT_COOLDOWN_TICKS = 600;
    public static final int MAX_CREW_PER_PLAYER = 6;

    /** Code review 2: what happens to an owned crew member entering a world. The entity is the truth (TK-018 #0). */
    public static final int JOIN_KEEP = 0, JOIN_READD = 1, JOIN_REMOVE = 2;

    /**
     * On the roster -> keep. Dismissed while unloaded -> remove. Otherwise the roster lost it (saved before the roster, server
     * crashed): back onto the roster if the owner has room, else removed (the cap holds).
     */
    public static int joinVerdict(boolean onRoster, boolean dismissed, int rosterCount) {
        if (dismissed) return JOIN_REMOVE;
        if (onRoster) return JOIN_KEEP;
        return rosterCount < MAX_CREW_PER_PLAYER ? JOIN_READD : JOIN_REMOVE;
    }

    /** Boarding: walk to the vehicle side for at most 20 s; then board directly if within 8 m of the seat, else give up. */
    public static final long WALK_TIMEOUT_TICKS = 400;
    public static final double DIRECT_BOARD_RADIUS = 8.0;
    /** A seat reservation lives 30 s. */
    public static final long RESERVATION_TICKS = 600;
    /** No boarding while the vehicle moves faster than this (m/s). */
    public static final double BOARD_MAX_SPEED = 1.0;
    /** Pause at the vehicle side before sitting (the "climb"). */
    public static final long CLIMB_TICKS = 10;
    /** Arrived at the approach point: horizontal distance and height difference. */
    public static final double ARRIVE_HORIZONTAL = 1.5;
    public static final double ARRIVE_HEIGHT = 2.0;
    /** The approach point sits this far outside the vehicle's world box. */
    public static final double APPROACH_MARGIN = 2.0;

    /**
     * User 11-18 ("1.5 格高的既无法攀爬又没法跳跃"): a route's one-cell step up is a jump, but the real rise from where the mob stands
     * can be more than a cell - the hull floats above the ground it stands on (a station is taken while its floor is up to 1.1
     * off the ground) - and a mob's jump tops out near 1.25. A step up whose rise is over {@link #JUMP_RISE} is climbed (carried,
     * the CLIMB key frames) when it is at most {@link #CLIMB_RISE_MAX} and the mob is beside it ({@link #CLIMB_REACH}); higher
     * stays a jump (the route re-plans when it fails), never a lift through a wall.
     */
    public static final double JUMP_RISE = 1.0, CLIMB_RISE_MAX = 2.5, CLIMB_REACH = 1.6;

    /**
     * User 11-18 ("下车会掉进地里"): getting out, the last carried move ends on the real ground beside the hull - lifted / lowered to
     * the standable point found there by up to {@link #EXIT_LIFT_MAX} (was 1.2: a hull sitting deeper left the body at the
     * station cell's floor, inside the ground); NaN = no standable point that close (the caller sets the mob down beside the
     * vehicle instead, never at the raw cell floor).
     */
    public static final double EXIT_LIFT_MAX = 2.5;

    public static double exitLift(double cellFloorY, double standY) {
        if (!Double.isFinite(cellFloorY) || !Double.isFinite(standY)) return Double.NaN;
        double d = standY - cellFloorY;
        return Math.abs(d) <= EXIT_LIFT_MAX ? d : Double.NaN;
    }

    /**
     * User 11-18: a point a crew member is put down at must be outside the vehicle's world box widened by half a body (VS would
     * push a body that overlaps the hull out, possibly down into the ground). Box = {min, max} world corners.
     */
    public static boolean outsideHull(double[] min, double[] max, double x, double y, double z, double halfWidth) {
        if (min == null || max == null) return true;
        return x <= min[0] - halfWidth || x >= max[0] + halfWidth || z <= min[2] - halfWidth || z >= max[2] + halfWidth
                || y >= max[1] || y + 1.8 <= min[1];
    }

    public static boolean stepNeedsClimb(double rise, double horiz) {
        return rise > JUMP_RISE && rise <= CLIMB_RISE_MAX && horiz <= CLIMB_REACH;
    }

    /** Following the owner. */
    public static final double FOLLOW_STOP = 3.0;
    public static final double FOLLOW_START = 6.0;
    public static final double FOLLOW_TELEPORT = 32.0;

    /** TAOV crew picked by the NPC tool: only within their own follow range (BaseCrewNpc FOLLOW_RANGE 32). */
    public static final double TAOV_PICK_RADIUS = 32.0;

    /** Seat entity: self check every 20 t; two consecutive misses kill the rider; an empty seat entity goes after 100 t. */
    public static final int SEAT_CHECK_INTERVAL = 20;
    public static final int SEAT_MISSES_TO_DIE = 2;
    /** Code review 1: after the seat block left its cell (moving=false), the seat entity probes every tick this long. */
    public static final int SEAT_PROBE_TICKS = 10;
    public static final int EMPTY_SEAT_DISCARD_TICKS = 100;
    /** Relocation: a same-id seat counts as "this seat, moved" only this close (plus how far the vehicle could have gone). */
    public static final double RELOCATE_BASE = 3.0;
    /**
     * After the ship under a seat is deleted (VS deleteShip hook, or the polling fallback noticing it): this long the seat waits
     * for a same-id seat to appear in the world (a disassembly putting the blocks back) without counting misses; then the riders
     * get off alive (card 3.3b; nobody dies because a ship was deleted).
     */
    public static final long SHIP_GONE_GRACE_TICKS = 40;

    /** Same bound as CampaignIntel.inWorld (package-private there): beyond it a point is a shipyard point. */
    public static final double WORLD_LIMIT = 2.7e7;

    // ---- CREW-P1b (card 3.2): boarding / leaving along a hull route
    /** No progress for this long (not counting waiting in a queue) = stuck (R10). */
    public static final long STUCK_TICKS = 40;
    /** Code review C1: waiting in a queue (for an entry / door / hatch, or beside a taken station) counts as progress this long
     *  at most; then it is being stuck (two parties waiting on each other's door never time out otherwise). */
    public static final long QUEUE_MAX_TICKS = 200;
    /** The queue point beside a taken station, this far out from it (card 3.2). */
    public static final double QUEUE_BACK = 1.5;

    /** Still a fair wait: queued since {@code since} (-1 = not queued). */
    public static boolean queueHolds(long now, long since) {
        return since >= 0 && now - since < QUEUE_MAX_TICKS;
    }
    /** Re-plans allowed before falling back (direct board within reach, or give up / land at the dismount point). */
    public static final int MAX_REPLANS = 1;
    /** Seat reservation renewal while an order makes progress (R6). */
    public static final long RESERVE_RENEW_TICKS = 200;
    /** A vehicle tilted more than this (degrees between its up and the world's up) is not walked (R11). */
    public static final double ROUTE_MAX_TILT_DEG = 15;
    /** A drop whose world height is above this is a scripted descent instead (vanilla: no fall damage up to 3 blocks, R12). */
    public static final double DROP_MAX_WORLD = 3.0;
    /** Scripted climb / hatch moves: ticks per cell of height. */
    public static final int SCRIPT_TICKS_PER_CELL = 5;

    // ---- CREW-P1b 3.6: the drill ("К машине!" / "По местам!")
    /** Standing at attention in line after getting out; the longest a crew waits in line for the others before mounting. */
    public static final long FORM_HOLD_TICKS = 40, FORM_GROUP_TIMEOUT = 200;
    /** Formation 2.5 m in front of the hull, 1.1 m apart; running speed factor for the drill and the walk to the hull. */
    public static final double FORM_DIST = 2.5, FORM_SPACING = 1.1, RUN_SPEED = 1.35;
    /** A formation place is reached within this horizontal distance. */
    public static final double FORM_ARRIVE = 0.6;

    /** Lateral offset of place {@code k} of {@code n} in the line (0 = right flank: the commander). */
    public static double formOffset(int k, int n) {
        return ((n - 1) / 2.0 - k) * FORM_SPACING;
    }

    // ---- CREW-P1c: mounting order, reports, salute, everybody a little different
    /** "По местам!": one after another, this many ticks apart (driver first, then gunner, commander last). */
    public static final long MOUNT_GAP = 10;
    /** The issuer this close to a man in line (m): he salutes. */
    public static final double SALUTE_DIST = 4.0;
    /** The same report for the same vehicle is not repeated within this many ticks (no chat flood). */
    public static final long REPORT_REPEAT_TICKS = 200;

    /** Mounting position by line rank ({@code CrewBoarding.rank}: 0 commander, 1 gunner, 2 driver, 3 others): the driver mounts
     *  first, the commander after his crew, anybody else last. */
    public static int mountPos(int rank) {
        return rank == 2 ? 0 : rank == 1 ? 1 : rank == 0 ? 2 : 3;
    }

    /** Ticks after "По местам!" the {@code n}-th (0-based, in mount order) starts to mount. */
    public static long mountDelay(int n) {
        return MOUNT_GAP * Math.max(0, n);
    }

    /** A stable 0..1 from a UUID's bits (splitmix finaliser; salt separates independent draws). */
    static double unit(long bits, long salt) {
        long z = bits + salt * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (z >>> 11) * 0x1.0p-53;
    }

    /** Personal running speed factor 0.9..1.1, the same for one man every time ({@code bits}: UUID most ^ least). */
    public static double personalSpeed(long bits) {
        return 0.9 + 0.2 * unit(bits, 1);
    }

    /** Personal reaction to an order, 0..8 ticks, the same for one man every time. */
    public static int personalDelay(long bits) {
        return (int) Math.min(8, Math.floor(unit(bits, 2) * 9));
    }

    /** R15: crew boarding only takes crew seats and the tank command seat (never troop seats or anything else). */
    public static boolean crewSeatBlock(String blockId) {
        return "radaraddon:crew_seat_driver".equals(blockId) || "radaraddon:crew_seat_gunner".equals(blockId)
                || "radaraddon:crew_seat_commander".equals(blockId) || "radaraddon:tank_command_seat".equals(blockId);
    }

    /** User 11-19 (CrewShipScan): a block cell inside an inclusive block box (a live turret cell there is not read twice). */
    public static boolean inBox(int x, int y, int z, int x0, int y0, int z0, int x1, int y1, int z1) {
        return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
    }

    /** R6: renew the seat reservation now. */
    public static boolean renewDue(long now, long lastRenew) {
        return now - lastRenew >= RESERVE_RENEW_TICKS;
    }

    /** Damage a seated crew member ignores (vanilla damage type paths); everything else, genericKill included, goes through. */
    private static final String[] SEATED_IMMUNE = {"in_wall", "cramming", "fall", "fly_into_wall"};

    public static final int RECRUIT_OK = 0, RECRUIT_COOLDOWN = 1, RECRUIT_FULL = 2;

    public static int recruitCode(long now, long lastRecruit, int alive) {
        if (alive >= MAX_CREW_PER_PLAYER) return RECRUIT_FULL;
        if (lastRecruit > 0 && now - lastRecruit < RECRUIT_COOLDOWN_TICKS && now >= lastRecruit) return RECRUIT_COOLDOWN;
        return RECRUIT_OK;
    }

    public static boolean inWorld(double x, double z) {
        return Double.isFinite(x) && Double.isFinite(z) && Math.abs(x) < WORLD_LIMIT && Math.abs(z) < WORLD_LIMIT;
    }

    public static boolean inWorld(double[] p) {
        return p != null && p.length >= 3 && Double.isFinite(p[1]) && inWorld(p[0], p[2]);
    }

    /** "minecraft:in_wall" or "in_wall". */
    public static boolean immuneWhileSeated(String damageTypeId) {
        if (damageTypeId == null) return false;
        String path = damageTypeId.startsWith("minecraft:") ? damageTypeId.substring(10) : damageTypeId;
        for (String s : SEATED_IMMUNE) if (s.equals(path)) return true;
        return false;
    }

    /** How far a moved seat may be from the reference point: 3 m plus how far the vehicle went since the reference was taken. */
    public static double relocateThreshold(double lastSpeed, long ticksSinceReference) {
        double v = Double.isFinite(lastSpeed) ? Math.max(0, lastSpeed) : 0;
        long t = Math.max(0, ticksSinceReference);
        return RELOCATE_BASE + v * t / 20.0;
    }

    public static double dist(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
