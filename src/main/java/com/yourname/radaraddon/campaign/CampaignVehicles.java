package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.fleet.FleetFlight;
import com.yourname.radaraddon.fleet.FleetLaunch;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.guidance.RadiatingEmitterKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Node ground vehicles (user 10-21, art/tor, art/gepard, art/t72): fixed campaign components spread 200-800 blocks
 * from the node, shown by
 * {@link CampaignVehicleBlock}. Destroyed ones leave a wreck block (unprotected, cleared when the replacement is laid)
 * and come back through {@link CampaignRuntime#repairComponents} after vehicle_recovery.
 * <ul>
 *   <li>Tor: own search/track radar, engages aircraft (VS craft in the air; never a player's body) out to tor_range
 *       with command-guided rounds: at most one guided round per vehicle until detonation or 10 s of lost guidance.\n *       The 8 s launch gap and 8-round magazine remain. Driven from the campaign tick even without loaded chunks.
 *       It radiates, so anti-radiation missiles can hunt it.</li>
 *   <li>Gepard: twin 35 mm firing real CBC autocannon rounds (CampaignGepardGun, gepard_rpm), block-entity driven,
 *       reaches farther (gepard_range).</li>
 *   <li>Armor: optional ground AI only. Legacy block registration is kept for old worlds and wrecks.</li>
 * </ul>
 */
public final class CampaignVehicles {
    private CampaignVehicles() {}

    public static final int TOR_CELLS = 8;
    /** Keep the prior 8 s cooldown and 8-round reload, in addition to the guided-round gate. */
    static final long TOR_GAP = 160, TOR_RELOAD = 1200;
    /** Cold vertical launch from the top of the combat module (model height 5.46). */
    static final double TOR_LAUNCH_Y = 5.8, TOR_LAUNCH_SPEED = .9;

    public static boolean vehicle(CampaignKind k) {
        return k == CampaignKind.TOR || k == CampaignKind.GEPARD || k == CampaignKind.ARMOR || k == CampaignKind.SMERCH;
    }

    /** Parked heading, fixed per unit (CampaignBases.state must return the same state every time). */
    static Direction facing(CampaignUnit u) {
        return Direction.from2DDataValue((int) Math.floorMod(u.contact * 31 + u.node, 4L));
    }

    /** Vehicles stand this far from the node centre (user 10-21: spread 200-800 blocks). */
    static final double SPREAD_MIN = 200, SPREAD_MAX = 800;
    /** With ground AI enabled a node has one armor group: about five tanks inside a 600-block area (radius 300) around a point in the spread band. */
    static final double TANK_AREA = 300, TANK_GAP = 40, VEHICLE_GAP = 30;
    static final int TANKS = 5, TRIES = 48;

    static boolean nodeTank(CampaignUnit u) {
        return u != null && u.kind == CampaignKind.ARMOR && u.group == 0;
    }

    /** Reconcile the two roles independently so enabling ground AI cannot duplicate existing air defence. */
    static void add(ServerLevel l, CampaignSavedData d, CampaignNode n) {
        deploy(l,d,n,true,CampaignGroundTanks.enabled(d));
    }

    private static void deploy(ServerLevel l, CampaignSavedData d, CampaignNode n, boolean defence, boolean tanks) {
        java.util.Random r = new java.util.Random(n.id * 0x9E3779B97F4A7C15L ^ d.clock ^ l.getSeed());
        java.util.List<Vec3> taken = new java.util.ArrayList<>();
        CampaignKind[] air = n.strike() || n.depot() ? new CampaignKind[0]
                : n.type.equals("PAC") || n.coastal() ? new CampaignKind[]{CampaignKind.TOR, CampaignKind.GEPARD, CampaignKind.GEPARD}
                : new CampaignKind[]{CampaignKind.TOR, CampaignKind.TOR, CampaignKind.GEPARD};
        if (!defence || !tanks) for (CampaignUnit u : d.units.values())
            if (u.node == n.id && !u.retired && u.group == 0 && vehicle(u.kind)) taken.add(u.pos);
        if (defence) for (CampaignKind k : air) {
            Vec3 p = spot(l, r, n.pos, SPREAD_MIN, SPREAD_MAX, taken, VEHICLE_GAP);
            if (p != null) CampaignRuntime.newUnit(d, n, k, p);
        }
        if (!tanks) return;
        Vec3 group = spot(l, r, n.pos, SPREAD_MIN, SPREAD_MAX, taken, VEHICLE_GAP);
        if (group == null) return;
        for (int i = 0; i < TANKS; i++) {
            Vec3 p = spot(l, r, group, 0, TANK_AREA, taken, TANK_GAP);
            if (p != null) CampaignRuntime.newUnit(d, n, CampaignKind.ARMOR, p);
        }
    }

    /** A dry ground point min..max from the centre and gap away from the others (generator heights: no chunk needed). */
    static Vec3 spot(ServerLevel l, java.util.Random r, Vec3 centre, double min, double max, java.util.List<Vec3> taken, double gap) {
        for (int t = 0; t < TRIES; t++) {
            if (spotProbes == 0) return null;
            if (spotProbes > 0) spotProbes--;
            double a = r.nextDouble() * Math.PI * 2, dist = min + Math.sqrt(r.nextDouble()) * (max - min);
            double x = Math.floor(centre.x + Math.cos(a) * dist), z = Math.floor(centre.z + Math.sin(a) * dist);
            if (!CampaignTerrain.dry(l, x, z)) continue;
            boolean crowded = false;
            for (Vec3 o : taken) if (Math.hypot(o.x - x, o.z - z) < gap) { crowded = true; break; }
            if (crowded) continue;
            int y = l.getChunkSource().getGenerator().getBaseHeight((int) x, (int) z, Heightmap.Types.WORLD_SURFACE_WG, l, l.getChunkSource().randomState());
            Vec3 p = new Vec3(x, y, z);
            taken.add(p);
            return p;
        }
        return null;
    }

    /** A vehicle whose pad cannot be laid (water, a player's base) moves to another point of its band instead of waiting forever. */
    static void reroll(ServerLevel l, CampaignSavedData d, CampaignNode n, CampaignUnit u) {
        java.util.Random r = new java.util.Random(u.contact * 31 + d.clock);
        java.util.List<Vec3> taken = new java.util.ArrayList<>();
        for (CampaignUnit o : d.units.values()) if (o != u && o.node == n.id && vehicle(o.kind) && !o.retired && !CampaignSiegeTanks.siege(o)) taken.add(o.pos);
        double off = Math.hypot(u.pos.x - n.pos.x, u.pos.z - n.pos.z);
        Vec3 p = u.kind == CampaignKind.ARMOR ? spot(l, r, u.pos, 8, 80, taken, TANK_GAP)
                : spot(l, r, n.pos, Math.max(SPREAD_MIN, off - 120), Math.min(SPREAD_MAX, off + 120), taken, VEHICLE_GAP);
        if (p != null) { u.pos = p; u.home = p; d.setDirty(); }
    }

    /** A node that goes down takes its garrison with it (wrecks), so its blocks never hold up the rebuild. */
    static void abandon(ServerLevel l, CampaignSavedData d, CampaignNode n) {
        for (CampaignUnit u : new java.util.ArrayList<>(d.units.values())) {
            if (u.node != n.id || !vehicle(u.kind) || !u.alive() || CampaignSiegeTanks.siege(u)) continue;   // PL-016 S5: a town defender only anchors on the node
            u.hp = 0;
            CampaignBases.destroy(l, d, u);
        }
    }

    // A destroyed vehicle still owns its slot until repairComponents replaces it.
    private static int missing(CampaignSavedData d, CampaignNode n) {
        int roles = (n.strike() || n.depot() ? 0 : 1) | (CampaignGroundTanks.enabled(d) ? 2 : 0);
        if (roles == 0) return 0;
        for (CampaignUnit u : d.units.values()) {
            if (u.node != n.id || u.retired || u.group != 0) continue;
            if (u.kind == CampaignKind.TOR || u.kind == CampaignKind.GEPARD) roles &= ~1;
            if (nodeTank(u)) roles &= ~2;
            if (roles == 0) break;
        }
        return roles;
    }

    static void ensure(ServerLevel l, CampaignSavedData d, CampaignNode n) {
        if (n.disabled) return;
        int roles = missing(d,n);
        if (roles == 0) return;
        long now = l.getGameTime();
        CampaignEnsureBackoff b = ENSURE_BACKOFF.get(n.id);
        if (b != null && now < b.next()) return;
        spotProbes = b == null ? -1 : ENSURE_PROBES; // first try as before; retries of a node that found no pad are capped
        try {
            deploy(l,d,n,(roles & 1)!=0,(roles & 2)!=0);
        } finally {
            spotProbes = -1;
        }
        d.setDirty();
        if (missing(d,n)==0) { ENSURE_BACKOFF.remove(n.id); return; }
        // PERF-3 (spark 10-30: 32 % of the server thread): no dry pad in the band, so add() placed nothing and the 1 Hz check
        // re-ran ~900 generator columns every second. Retry later, doubling the wait, and probe at most ENSURE_PROBES per try.
        CampaignEnsureBackoff next = CampaignEnsureBackoff.after(b, now, ENSURE_RETRY_MIN, ENSURE_RETRY_MAX);
        ENSURE_BACKOFF.put(n.id, next);
        if (b == null) RadarAddonMod.LOGGER.warn("Campaign node {} at {}: no dry ground for its vehicles within {}-{} blocks; retrying in {} s",
                n.id, BlockPos.containing(n.pos).toShortString(), (int) SPREAD_MIN, (int) SPREAD_MAX, next.delay() / 20);
    }

    /** ensure(): dry-ground probes allowed per attempt, and the retry wait after an attempt that placed nothing (doubles up to the max). */
    static final int ENSURE_PROBES = 64;
    static final long ENSURE_RETRY_MIN = 1200, ENSURE_RETRY_MAX = 24000;
    /** Per-node retry state (not saved: a restart simply tries once more). */
    private static final java.util.Map<Integer, CampaignEnsureBackoff> ENSURE_BACKOFF = new java.util.HashMap<>();
    /** Remaining dry() probes for the current ensure() attempt; -1 = unlimited (add from other callers, reroll). */
    private static int spotProbes = -1;

    static void clearEnsureBackoff() { ENSURE_BACKOFF.clear(); }

    /** Salvage from a mined wreck: emerald cheques (9 per stack item), never the vehicle itself. */
    static int salvage(CampaignKind k, double base) {
        return (int) Math.round(base * (k == CampaignKind.SMERCH ? 2.5 : k == CampaignKind.TOR ? 2 : k == CampaignKind.GEPARD ? 1.5 : 1));
    }

    /** Tor fires one guided round per VEHICLE (contact ID). Released rounds may finish their ballistic flight.
     *  Saved-shot fallback covers the first second after server reload, before runtime shots hydrate.
     *  Gepard and other weapon sources are deliberately not considered. */
    public static boolean torFireBlocked(CampaignSavedData d, CampaignUnit u,
                                         java.util.Collection<CampaignShot> live) {
        if (u == null || u.kind != CampaignKind.TOR) return false;
        java.util.Set<java.util.UUID> known = new java.util.HashSet<>();
        for (CampaignShot s : live) {
            known.add(s.id);
            if (s.source == u.contact && !s.ended && !s.torReleased) return true;
        }
        for (var row : d.shots.entrySet()) {
            if (known.contains(row.getKey())) continue;
            var saved = row.getValue();
            if (saved.getLong("source") == u.contact && !saved.getBoolean("torReleased")) return true;
        }
        return false;
    }

    /** Tor fire control, once per second from CampaignBases.tick, independently of the node radar. */
    static void tor(ServerLevel l, CampaignSavedData d, CampaignNode n) {
        if (!CampaignIff.armed(n)) return;
        double range = d.config.get("tor_range");
        for (CampaignUnit u : d.units.values()) {
            if (u.node != n.id || u.kind != CampaignKind.TOR || !u.alive()) continue;
            RadiatingEmitterIndex.upsert(l, BlockPos.containing(u.pos), u.contact, RadiatingEmitterKind.SEARCH, u.radiating);
            if (!u.radiating) continue;
            if (u.ammo <= 0) {
                if (d.clock < u.restartAfter) continue;
                u.ammo = TOR_CELLS;
                d.setDirty();
            }
            if (d.clock < u.restartAfter) continue;
            if (torFireBlocked(d, u, CampaignCombat.shots(l))) continue;
            var station = CampaignIff.station(l,u);
            ServerPlayer best = null;
            double bestD = range * range;
            for (ServerPlayer p : l.players()) {
                // Aircraft only (user 10-21): a player on foot or on elytra is for the CIWS and the Gepard, never the Tor.
                if (!CampaignIff.hostile(l,d,n,station,p) || !CampaignIntel.airborne(l, p) || CampaignIntel.playerShip(p) == 0) continue;
                double d2 = CampaignIntel.playerPos(p).distanceToSqr(u.pos);
                if (d2 > bestD || !CampaignIntel.enemySees(l, u, p, range)) continue;
                best = p;
                bestD = d2;
            }
            if (best == null) continue;
            if (launch(l, d, u, best)) d.setDirty();
        }
    }

    private static boolean launch(ServerLevel l, CampaignSavedData d, CampaignUnit u, ServerPlayer target) {
        CampaignRuntime.engage(l, d, u, target, true);
        Projectile arrow = FleetLaunch.create(l, FleetRound.S400_9M96E2);
        if (arrow == null) return false;
        var echo = CampaignSamRadar.channel(u,CampaignIntel.playerShip(target));
        if (!echo.fresh(d.clock)) return false;
        Vec3 aim = echo.position;
        Vec3 to = aim.subtract(u.pos), flat = new Vec3(to.x, 0, to.z);
        flat = flat.lengthSqr() < 1 ? new Vec3(0, 0, 1) : flat.normalize();
        Vec3 dir = new Vec3(flat.x * .25, 1, flat.z * .25).normalize();
        Vec3 start = u.pos.add(.5, TOR_LAUNCH_Y, .5);
        arrow.setPos(start);
        arrow.setDeltaMovement(dir.scale(TOR_LAUNCH_SPEED));
        FleetFlight.initialize(arrow, dir);
        arrow.getPersistentData().putLong("CampaignSource", u.contact);
        arrow.getPersistentData().putLong("target_ship", CampaignIntel.playerShip(target));
        if (!CampaignCombat.adopt(l, arrow)) {
            u.restartAfter = d.clock + 40;
            return false;
        }
        CampaignCombat.seedTrack(l, arrow.getUUID(), echo);
        u.ammo = Math.max(0, u.ammo - 1);
        u.restartAfter = d.clock + (u.ammo == 0 ? TOR_RELOAD : TOR_GAP);
        CampaignLaunchFx.coldLaunch(l, start.x, start.y, start.z);
        return true;
    }

    /** Command guidance for a Tor round: the Tor must be alive and still within reach of the target. */
    static boolean torGuides(CampaignSavedData d, CampaignUnit launcher, Vec3 target) {
        if (launcher == null || launcher.kind != CampaignKind.TOR || !launcher.alive() || !launcher.radiating || target == null) return false;
        double reach = d.config.get("tor_range") * 1.2;
        return launcher.pos.distanceToSqr(target) <= reach * reach;
    }

    /** A dead Tor stops radiating at once (ARMs lose it like a shut-down radar). */
    static void forget(ServerLevel l, CampaignUnit u) {
        if (u.kind == CampaignKind.TOR) RadiatingEmitterIndex.remove(l, BlockPos.containing(u.pos));
    }
}
