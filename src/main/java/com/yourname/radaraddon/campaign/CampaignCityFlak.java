package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.campaign.city.CityFlakAim;
import com.yourname.radaraddon.campaign.city.CityFlakVerdict;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PL-016 S4b (user 11-06): the town air-defence ring. The guns S4a built (CampaignCityGuns: built, enabled muzzles) fire void-spawned
 * rounds (CampaignCityFlakShot: light = CBC flak_autocannon, heavy = CBCMS antiair_he_shell, both proximity-fused) at players'
 * aircraft in sight. Which towns fire: the capital always; a zone's main town while it is under siege or for two minutes after a
 * player's aircraft is seen near an explosion in it ("惹了才打"); never a town the players took, never a scenery town. Guns do not
 * turn (user accepted). Budgets: light 120 a minute (2 s on, 2 s off), heavy 20 a minute, at most 64 rounds in flight in the world
 * (the guns nearest their targets fire first), targets looked for four times a second. D8 (user 11-06 "可以被炸到停火"): explosions
 * at a gun site wear it down (heavy 4, light 3 hits); a silenced site in the capital comes back after 20 minutes, in a main town
 * when its siege ends; the blocks do not change (fixtures). Damage and silence are not saved (a restart repairs). Gated by
 * city_siege. Server only; top-level; state cleared on level unload.
 * <p>Integration 11-06 ("城市防空不开火", no line in the log said why): a target is the nearest players' aircraft - TAOV's class or a
 * hull flying above the ground or sea (CampaignCiws.pickAir, as the S8 shoulder SAM) - no longer the nearest hull of any kind that
 * then had to be of TAOV's aircraft class (a player-built aircraft TAOV does not know never was one, and a nearer ship hid an
 * aircraft); and every town with a player near says at most every five minutes why it fires or not and what its guns met
 * (CityFlakVerdict: "town N flak: guns X built Y, firing=否（原因）").
 * <p>User 11-06 after testing (four fixes): (1) rounds hit the houses by the guns - the old check was a straight line from the
 * muzzle to the target, while the round flew to a lead point and dropped, and was made inside the muzzle block: now the round is
 * made {@link CityFlakAim#OUT} out along the aim and its real path (CityFlakAim.path, gravity and drag) is tested for blocks from
 * the muzzle on; (2) heavy rounds carry a timed fuze set to the solved meeting tick (CampaignCityFlakShot); (3) only targets and
 * aims 35..90 degrees up (under 35 the next aircraft, or none); (4) a gun whose chunk is not entity-ticking neither fires nor counts,
 * and a round is not fired along a path through a chunk that is not ticking (it would stand still there). The 1000-block player
 * gate on a town stays.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class CampaignCityFlak {
    static final double LIGHT_RANGE = 500, HEAVY_RANGE = 900;
    /** Ticks between rounds: light 120 a minute, heavy 20 a minute; light bursts 2 s then rests 2 s. */
    static final int LIGHT_GAP = 10, HEAVY_GAP = 60, BURST = 40, REST = 40;
    /** Rounds in flight in the world at most; how long a round counts as in flight (ticks). */
    static final int IN_FLIGHT = 64, LIGHT_LIFE = 80, HEAVY_LIFE = 130;
    /** A target must be this far above its ground (so a parked or taxiing aircraft is left alone). */
    static final double MIN_AGL = 8;
    /** Explosions at a site within this distance wear it down; hits a site takes; silence in the capital (ticks). */
    static final double SITE_HIT = 6;
    static final int HEAVY_HP = 4, LIGHT_HP = 3;
    static final long CAPITAL_REPAIR = 20 * 60 * 20;
    /** A main town fires this long after a player's aircraft was seen near an explosion in it (ticks); that watch reaches this far out. */
    static final long PROVOKED_FOR = 2 * 60 * 20;
    static final double PROVOKE_REACH = 200, AIRCRAFT_NEAR = 400;
    /** Towns are looked at only with a player within this of their edge. */
    static final double WAKE = 1000;

    /** Per gun (town slot, id): its target, cooldown, burst, and its site's wear. */
    private static final Map<Long, long[]> GUN = new HashMap<>();          // {keepShip, cool, burstTicks}
    private static final Map<Long, int[]> SITE_HITS = new HashMap<>();     // (slot, site) -> {hits}
    private static final Map<Long, Long> SILENT_UNTIL = new HashMap<>();   // (slot, site) -> tick (Long.MAX_VALUE: until the siege ends)
    private static final Map<Integer, Long> PROVOKED = new HashMap<>();    // town slot -> tick
    private static final ArrayDeque<Long> FLYING = new ArrayDeque<>();     // tick each live round expires
    private static final Map<Integer, List<CityGun>> ACTIVE = new HashMap<>();
    /** STRIKE-2: active towns that fire only for a bombing contract (scattered aim); refreshed with ACTIVE. */
    private static final java.util.Set<Integer> MOOD = new java.util.HashSet<>();
    private static final java.util.Random RNG = new java.util.Random();
    /** Per town: the window's counters (CityFlakVerdict) and when its last line was logged; when city_siege 0 was last logged. */
    private static final Map<Integer, int[]> WINDOW = new HashMap<>();
    private static final Map<Integer, Long> LOGGED = new HashMap<>();
    private static long LOGGED_OFF = Long.MIN_VALUE;
    /** Every built, enabled gun, refreshed once a second (explosions are checked against this, not a fresh list each time). */
    private static List<CityGun> ALL = new ArrayList<>();
    /** The guns work every STEP ticks (four times a second); the fire gaps are multiples of it. */
    static final int STEP = 5;
    /** A gun whose round's path met blocks or a chunk not ticking waits this long before it tries again (ticks). */
    static final int HOLD = 20;

    private CampaignCityFlak() {}

    static long key(int slot, int id) {
        return ((long) slot << 32) | (id & 0xffffffffL);
    }

    /** Every tick from CampaignRuntime; works four times a second (cheap when no town is active). */
    public static void tick(ServerLevel l, CampaignSavedData d) {
        if (!CampaignCitySiege.enabled(d) && !CampaignStrikeFlak.any()) {   // STRIKE-2: a bombing contract's town fires even with city_siege 0
            if (!ACTIVE.isEmpty()) ACTIVE.clear();
            long now = l.getGameTime();
            if (d.clock % 20 == 0 && CityFlakVerdict.due(now, LOGGED_OFF)) {
                int n = CampaignCityGuns.all(l).size();
                if (n > 0) { LOGGED_OFF = now; RadarAddonMod.LOGGER.info("Campaign town flak: city_siege=0, no town fires ({} guns stand)", n); }
            }
            return;
        }
        long now = l.getGameTime();
        if (d.clock % 20 == 0) refresh(l, d, now);
        if (ACTIVE.isEmpty() || d.clock % STEP != 0) return;
        while (!FLYING.isEmpty() && FLYING.peekFirst() <= now) FLYING.pollFirst();
        List<double[]> ready = new ArrayList<>();   // {distance to target, index into guns/aims}
        List<CiwsVsTargeting.Aim> aims = new ArrayList<>();
        List<CityGun> guns = new ArrayList<>();
        for (Map.Entry<Integer, List<CityGun>> town : ACTIVE.entrySet()) {
            if(CampaignCitySiege.taken(l,town.getKey()) || CampaignNuke.phase(l,town.getKey())==1)continue;
            int[] c = WINDOW.computeIfAbsent(town.getKey(), k -> new int[CityFlakVerdict.N]);
            c[CityFlakVerdict.STEPS]++;
            for (CityGun g : town.getValue()) {
                if (silenced(g, now)) continue;
                Vec3 m = muzzle(g);
                // user 11-06: a gun whose chunk is not entity-ticking neither fires nor counts (its rounds stood still there and all
                // flew at once when a player came back)
                if (!l.isPositionEntityTicking(BlockPos.containing(m))) { c[CityFlakVerdict.IDLE]++; continue; }
                long[] st = GUN.computeIfAbsent(key(g.town(), g.id()), x -> new long[]{0, 0, 0});   // {target ship, cooldown, burst clock}
                st[1] = Math.max(0, st[1] - STEP);
                boolean heavy = g.kind() == CityGun.HEAVY;
                if (!heavy) { st[2] += STEP; if (st[2] >= BURST + REST) st[2] = 0; }   // BURST ticks on, REST ticks off
                CiwsVsTargeting.Aim aim = target(l, m, st[0], heavy ? HEAVY_RANGE : LIGHT_RANGE, c);
                st[0] = aim != null ? aim.shipId() : 0;
                if (aim != null) c[CityFlakVerdict.AIMED]++;
                if (aim == null || st[1] > 0 || !heavy && st[2] >= BURST) continue;
                ready.add(new double[]{aim.dist(), guns.size()});
                aims.add(aim);
                guns.add(g);
            }
        }
        ready.sort((x, y) -> Double.compare(x[0], y[0]));   // the guns nearest their targets fire first
        for (double[] r : ready) {
            if (FLYING.size() >= IN_FLIGHT) break;
            int i = (int) r[1];
            CityGun g = guns.get(i);
            CiwsVsTargeting.Aim aim = aims.get(i);
            boolean heavy = g.kind() == CityGun.HEAVY;
            Vec3 m = muzzle(g);
            int[] c = WINDOW.computeIfAbsent(g.town(), k -> new int[CityFlakVerdict.N]);
            int result = dispatch(l, m, aim, heavy, g.town(), -(900000L + g.town()), now);
            if (result == CityFlakVerdict.SHOT) {
                c[CityFlakVerdict.SHOT]++;
                if (com.yourname.radaraddon.debug.AirCombatProbe.enabled()) {
                    CampaignCityData data=CampaignCityData.get(l);
                    com.yourname.radaraddon.debug.AirCombatProbe.cityShot(
                            g.town()>=0 && g.town()<data.state.length && CampaignCitySiege.capital(data,g.town()), heavy);
                }
                GUN.get(key(g.town(), g.id()))[1] = heavy ? HEAVY_GAP : LIGHT_GAP;
            } else if (result == CityFlakVerdict.FAILED) {
                c[CityFlakVerdict.FAILED]++;
            } else {
                c[result]++;
                if (result == CityFlakVerdict.PATH || result == CityFlakVerdict.PATH_IDLE)
                    GUN.get(key(g.town(), g.id()))[1] = HOLD;
            }
        }
    }

    /** Shared with outlying posts. A negative slot has no contract or town wear state. */
    static int dispatch(ServerLevel l, Vec3 m, CiwsVsTargeting.Aim aim, boolean heavy, int slot, long source, long now) {
        double[] sol = CampaignCityFlakShot.solve(m, aim.pos(), aim.velTick(), heavy);
        if (sol == null) return CityFlakVerdict.NO_AIR;
        if (slot >= 0 && MOOD.contains(slot) && CampaignStrikeFlak.scatterAt(aim.pos().y - townLevel(l, slot), l.isNight()))
            sol = CampaignStrikeFlak.scatter(sol, RNG.nextDouble(), RNG.nextDouble(), RNG.nextDouble(), RNG.nextDouble());
        if (!CityFlakAim.elevOk(sol[0], sol[1], sol[2])) { return CityFlakVerdict.ANGLE; }
        Vec3 at = m.add(sol[0], sol[1], sol[2]);
        if (CampaignGepardGun.friendlyInLine(l, m, at, aim.shipId())) return CityFlakVerdict.FRIENDLY;
        int path = pathClear(l, m, sol, heavy);
        if (path != 0) { return path; }
        Vec3 from = m.add(at.subtract(m).normalize().scale(CityFlakAim.OUT));
        boolean shot = heavy ? CampaignCityFlakShot.heavy(l, from, at, sol[3], HEAVY_RANGE, source)
                : CampaignCityFlakShot.light(l, from, at, LIGHT_RANGE, source);
        if (!shot) return CityFlakVerdict.FAILED;
        CampaignGepardGun.effects(l, m, at.subtract(m).normalize());
        account(now, heavy);
        return CityFlakVerdict.SHOT;
    }

    static boolean available(long now) {
        while (!FLYING.isEmpty() && FLYING.peekFirst() <= now) FLYING.pollFirst();
        return FLYING.size() < IN_FLIGHT;
    }

    static void account(long now, boolean heavy) {
        FLYING.addLast(now + (heavy ? HEAVY_LIFE : LIGHT_LIFE));
    }

    /** Once a second: which towns fire, and their guns; a town with a player near says why, at most every five minutes. */
    private static void refresh(ServerLevel l, CampaignSavedData d, long now) {
        ACTIVE.clear();
        MOOD.clear();
        boolean sieges = CampaignCitySiege.enabled(d);
        CampaignCityData cd = CampaignCityData.get(l);
        Map<Integer, List<CityGun>> byTown = new HashMap<>();
        Map<Integer, Integer> listed = new HashMap<>();                       // guns that fire, built or not
        List<CityGun> all = new ArrayList<>();
        for (CityGun g : CampaignCityGuns.all(l)) {
            listed.merge(g.town(), 1, Integer::sum);
            if (g.built()) { all.add(g); byTown.computeIfAbsent(g.town(), k -> new ArrayList<>()).add(g); }
        }
        ALL = all;
        for (int slot = 0; slot < cd.state.length; slot++) {
            if (cd.state[slot] != CampaignCityData.BUILDING && cd.state[slot] != CampaignCityData.BUILT || CampaignCityBuild.undoing(slot)) continue;
            List<CityGun> guns = byTown.getOrDefault(slot, List.of());
            boolean taken = CampaignCitySiege.taken(l, slot);
            boolean capital = CampaignCitySiege.capital(cd, slot);
            boolean main = CampaignCitySiege.mainOf(l, CampaignCitySiege.zoneOf(slot)) == slot;   // scenery towns' guns never fire
            boolean besieged = CampaignCitySiege.besieged(slot);
            Long p = PROVOKED.get(slot);
            boolean provoked = p != null && now - p <= PROVOKED_FOR;
            if (!taken && (capital || main) && (capital || besieged || provoked) && !besieged)
                for (Map.Entry<Long, Long> s : SILENT_UNTIL.entrySet())       // a main town's silenced sites come back when its siege ends
                    if ((int) (s.getKey() >> 32) == slot && s.getValue() == Long.MAX_VALUE) s.setValue(now);
            Vec3 c = new Vec3(cd.x[slot] + .5, cd.ey[slot], cd.z[slot] + .5);
            int near = 0, onFoot = 0, exempt = 0;
            for (ServerPlayer pl : l.players()) {
                if (CampaignFront.flat(CampaignIntel.playerPos(pl), c) > cd.radius[slot] + WAKE) continue;
                near++;
                if (CampaignIntel.exempt(d, pl)) exempt++;
                else if (CampaignIntel.playerShip(pl) == 0) onFoot++;
            }
            String why = CityFlakVerdict.why(cd.gunState[slot] != CampaignCityData.GUNS_UNKNOWN, listed.getOrDefault(slot, 0), guns.size(),
                    taken, capital, main, besieged, provoked, near > 0);
            // STRIKE-2: a town a player is bombing for a contract fires for the atmosphere (any town with built guns, not one being
            // besieged - a siege keeps its true aim); its provocation by the bombs does not make it accurate
            int mode = CampaignStrikeFlak.mode(sieges, why, CampaignStrikeFlak.target(slot), taken, besieged, !guns.isEmpty(), near > 0);
            if (mode == CampaignStrikeFlak.MOOD) {
                ACTIVE.put(slot, guns);
                MOOD.add(slot);
                why = null;
            } else if (mode == CampaignStrikeFlak.TRUE_AIM) ACTIVE.put(slot, guns);
            else if (!sieges) why = "city_siege=0";
            if (near > 0 && CityFlakVerdict.due(now, LOGGED.getOrDefault(slot, Long.MIN_VALUE))) {
                LOGGED.put(slot, now);
                RadarAddonMod.LOGGER.info("Campaign {}{}", CityFlakVerdict.line(slot, listed.getOrDefault(slot, 0), guns.size(), why, WINDOW.remove(slot), near, onFoot, exempt),
                        MOOD.contains(slot) ? " [bombing contract: atmosphere fire, scattered aim]" : "");
            }
        }
    }

    /** The town's paved level (its ground for the strike altitude rule); sea level + 7 when unknown. */
    private static double townLevel(ServerLevel l, int slot) {
        CampaignCityData cd = CampaignCityData.get(l);
        return slot >= 0 && slot < cd.ey.length && cd.ey[slot] != 0 ? cd.ey[slot] : l.getSeaLevel() + 7;
    }

    private static Vec3 muzzle(CityGun g) {
        return new Vec3(g.x() + .5, g.y() + .5, g.z() + .5);
    }

    /**
     * A players' aircraft in range (the nearest: TAOV's class or a hull flying above the ground or sea), in sight from the muzzle and
     * above its ground; keeps the current one when still good. Counts in c why there was none.
     */
    private static CiwsVsTargeting.Aim target(ServerLevel l, Vec3 m, long keep, double range, int[] c) {
        return target(l, m, keep, range, c, id -> true);
    }

    static CiwsVsTargeting.Aim target(ServerLevel l, Vec3 m, long keep, double range, int[] c,
                                      java.util.function.LongPredicate allowed) {
        int[] why = {CityFlakVerdict.NO_AIR};   // the first reason an aircraft in reach was passed over
        // user 11-06: under 35 degrees up is no target (the rounds came down on the players' tanks and cars): the next one, or none
        CiwsVsTargeting.Aim a = CampaignCiws.pickAir(l, m, keep, range, x -> {
            if (!allowed.test(x.shipId())) return false;
            Vec3 d = x.pos().subtract(m);
            int no = !CityFlakAim.elevOk(d.x, d.y, d.z) ? CityFlakVerdict.ANGLE : !aloft(l, x.pos()) ? CityFlakVerdict.LOW
                    : !inSight(l, m, x.pos()) ? CityFlakVerdict.BLOCKED : -1;
            if (no >= 0 && why[0] == CityFlakVerdict.NO_AIR) why[0] = no;
            return no < 0;
        });
        if (a == null && c != null) c[why[0]]++;
        return a;
    }

    /**
     * user 11-06 ("炮弹经常打到旁边的房子上"): the round's path, as CityFlakAim flies it, from the muzzle out to {@link CityFlakAim#CLEAR}
     * short of the meeting point: every point in an entity-ticking chunk (a round never flies into a chunk where it would stand
     * still) and no block on the way (the muzzle-to-shell-start leg included: a wall by the pit holds that gun). 0 when clear, else
     * the CityFlakVerdict counter to bump. Only ticking (so loaded) chunks are read.
     */
    private static int pathClear(ServerLevel l, Vec3 m, double[] sol, boolean heavy) {
        double[][] pts = CampaignCityFlakShot.path(sol, heavy);
        Vec3 meet = m.add(sol[0], sol[1], sol[2]);
        if (pts.length == 0 || !l.isPositionEntityTicking(BlockPos.containing(meet))) return CityFlakVerdict.PATH_IDLE;
        Vec3 prev = m;
        for (double[] p : pts) {
            Vec3 next = m.add(p[0], p[1], p[2]);
            if (!l.isPositionEntityTicking(BlockPos.containing(next))) return CityFlakVerdict.PATH_IDLE;
            // loaded chunks only (spark qShWKCxNww: Level.clip loaded/generated chunks on the way, 1.5-3 s ticks)
            com.yourname.radaraddon.vs2.WorldShipRayHit hit = com.yourname.radaraddon.vs2.WorldShipRayClip.clipWorld(l, prev, next);
            if (!hit.miss()) return CityFlakVerdict.PATH;
            prev = next;
        }
        return 0;
    }

    private static boolean aloft(ServerLevel l, Vec3 p) {
        BlockPos b = BlockPos.containing(p);
        if (!l.isLoaded(b)) return true;
        return p.y - l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()) > MIN_AGL;
    }

    /** Nothing solid between the muzzle and the target (only the loaded part of the line is tested). */
    private static boolean inSight(ServerLevel l, Vec3 m, Vec3 p) {
        Vec3 from = m.add(p.subtract(m).normalize().scale(1.5));
        if (!l.isLoaded(BlockPos.containing(p))) return true;
        // spark qShWKCxNww (11-06): Level.clip (VS clipIncludeShips) over a 500-900 block line read every block through
        // Level.getBlockState and loaded, even generated, chunks on the way: 10.6 % of the server thread, 1.5-3 s ticks. Loaded
        // chunks only (an unloaded stretch counts as clear; the path check before firing only accepts ticking chunks anyway).
        com.yourname.radaraddon.vs2.WorldShipRayHit hit = com.yourname.radaraddon.vs2.WorldShipRayClip.clipWorld(l, from, p);
        return hit.miss() || hit.location().distanceToSqr(p) < 16;
    }

    private static boolean silenced(CityGun g, long now) {
        Long until = SILENT_UNTIL.get(key(g.town(), g.site()));
        if (until == null) return false;
        if (until == Long.MAX_VALUE || now < until) return true;
        SILENT_UNTIL.remove(key(g.town(), g.site()));
        SITE_HITS.remove(key(g.town(), g.site()));
        return false;
    }

    /** D8: explosions wear gun sites down; an explosion in a main town with a players' aircraft near provokes its guns. */
    @SubscribeEvent
    public static void explosion(ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel l)) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!d.enabled || !CampaignCitySiege.enabled(d) && !CampaignStrikeFlak.any()) return;   // STRIKE-2: bombing can silence sites
        Vec3 at = e.getExplosion().getPosition();
        long now = l.getGameTime();
        CampaignCityData cd = CampaignCityData.get(l);
        for (CityGun g : ALL) {
            if (muzzle(g).distanceTo(at) > SITE_HIT + 4) continue;   // the muzzle stands a few blocks above the pit
            long sk = key(g.town(), g.site());
            if (SILENT_UNTIL.containsKey(sk)) continue;
            int[] hits = SITE_HITS.computeIfAbsent(sk, k -> new int[1]);
            hits[0]++;
            if (hits[0] < (g.kind() == CityGun.HEAVY ? HEAVY_HP : LIGHT_HP)) continue;
            boolean capital = g.town() >= 0 && g.town() < cd.state.length && CampaignCitySiege.capital(cd, g.town());
            SILENT_UNTIL.put(sk, capital ? now + CAPITAL_REPAIR : Long.MAX_VALUE);
            RadarAddonMod.LOGGER.info("[Siege] town {} gun site {} silenced{}", g.town(), g.site(), capital ? " for 20 min" : " until the siege ends");
        }
        for (int slot = 0; slot < cd.state.length; slot++) {
            if (cd.state[slot] != CampaignCityData.BUILT) continue;
            Vec3 c = new Vec3(cd.x[slot] + .5, at.y, cd.z[slot] + .5);
            if (CampaignFront.flat(at, c) > cd.radius[slot] + PROVOKE_REACH) continue;
            for (ServerPlayer p : l.players()) {
                if (CampaignIntel.exempt(d, p) || !CampaignIntel.airborne(l, p)) continue;
                if (CampaignIntel.playerPos(p).distanceTo(at) <= AIRCRAFT_NEAR) { PROVOKED.put(slot, now); break; }
            }
        }
    }

    /** A town's siege ended (won or stopped): its gun sites' wear, silence and provocation are forgotten. */
    public static void forget(int slot) {
        SITE_HITS.keySet().removeIf(k -> (int) (k >> 32) == slot);
        SILENT_UNTIL.keySet().removeIf(k -> (int) (k >> 32) == slot);
        GUN.keySet().removeIf(k -> (int) (k >> 32) == slot);
        PROVOKED.remove(slot);
        ACTIVE.remove(slot);
        MOOD.remove(slot);
        WINDOW.remove(slot);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (!(e.getLevel() instanceof ServerLevel)) return;
        GUN.clear();
        SITE_HITS.clear();
        SILENT_UNTIL.clear();
        PROVOKED.clear();
        FLYING.clear();
        ACTIVE.clear();
        MOOD.clear();
        WINDOW.clear();
        LOGGED.clear();
        LOGGED_OFF = Long.MIN_VALUE;
        ALL = new ArrayList<>();
    }
}
