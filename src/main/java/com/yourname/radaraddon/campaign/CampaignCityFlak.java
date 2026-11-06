package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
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
    /** Every built, enabled gun, refreshed once a second (explosions are checked against this, not a fresh list each time). */
    private static List<CityGun> ALL = new ArrayList<>();
    /** The guns work every STEP ticks (four times a second); the fire gaps are multiples of it. */
    static final int STEP = 5;

    private CampaignCityFlak() {}

    static long key(int slot, int id) {
        return ((long) slot << 32) | (id & 0xffffffffL);
    }

    /** Every tick from CampaignRuntime; works four times a second (cheap when no town is active). */
    public static void tick(ServerLevel l, CampaignSavedData d) {
        if (!CampaignCitySiege.enabled(d)) { if (!ACTIVE.isEmpty()) ACTIVE.clear(); return; }
        long now = l.getGameTime();
        if (d.clock % 20 == 0) refresh(l, now);
        if (ACTIVE.isEmpty() || d.clock % STEP != 0) return;
        while (!FLYING.isEmpty() && FLYING.peekFirst() <= now) FLYING.pollFirst();
        List<double[]> ready = new ArrayList<>();   // {distance to target, index into guns/aims}
        List<CiwsVsTargeting.Aim> aims = new ArrayList<>();
        List<CityGun> guns = new ArrayList<>();
        for (List<CityGun> town : ACTIVE.values()) {
            for (CityGun g : town) {
                if (silenced(g, now)) continue;
                long[] st = GUN.computeIfAbsent(key(g.town(), g.id()), x -> new long[]{0, 0, 0});   // {target ship, cooldown, burst clock}
                st[1] = Math.max(0, st[1] - STEP);
                boolean heavy = g.kind() == CityGun.HEAVY;
                if (!heavy) { st[2] += STEP; if (st[2] >= BURST + REST) st[2] = 0; }   // BURST ticks on, REST ticks off
                Vec3 m = muzzle(g);
                CiwsVsTargeting.Aim aim = target(l, m, st[0], heavy ? HEAVY_RANGE : LIGHT_RANGE);
                st[0] = aim != null ? aim.shipId() : 0;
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
            double speed = heavy ? CampaignCityFlakShot.HEAVY_SPEED : CampaignGepardGun.SPEED;
            Vec3 at = CampaignCityFlakShot.lead(m, aim.pos(), aim.velTick(), speed, heavy ? CampaignCityFlakShot.HEAVY_G : CampaignCityFlakShot.LIGHT_G);
            if (CampaignGepardGun.friendlyInLine(l, m, at, aim.shipId())) continue;
            long source = -(900000L + g.town());
            boolean shot = heavy ? CampaignCityFlakShot.heavy(l, m, at, HEAVY_RANGE, source) : CampaignCityFlakShot.light(l, m, at, LIGHT_RANGE, source);
            if (!shot) continue;
            CampaignGepardGun.effects(l, m, at.subtract(m).normalize());
            FLYING.addLast(now + (heavy ? HEAVY_LIFE : LIGHT_LIFE));
            GUN.get(key(g.town(), g.id()))[1] = heavy ? HEAVY_GAP : LIGHT_GAP;
        }
    }

    /** Once a second: which towns fire, and their guns. */
    private static void refresh(ServerLevel l, long now) {
        ACTIVE.clear();
        CampaignCityData cd = CampaignCityData.get(l);
        Map<Integer, List<CityGun>> byTown = new HashMap<>();
        List<CityGun> all = new ArrayList<>();
        for (CityGun g : CampaignCityGuns.all(l)) if (g.built()) { all.add(g); byTown.computeIfAbsent(g.town(), k -> new ArrayList<>()).add(g); }
        ALL = all;
        for (Map.Entry<Integer, List<CityGun>> e : byTown.entrySet()) {
            int slot = e.getKey();
            if (slot < 0 || slot >= cd.state.length || CampaignCitySiege.taken(l, slot)) continue;
            boolean capital = CampaignCitySiege.capital(cd, slot);
            boolean main = CampaignCitySiege.mainOf(l, CampaignCitySiege.zoneOf(slot)) == slot;
            if (!capital && !main) continue;   // scenery towns' guns never fire
            boolean besieged = CampaignCitySiege.besieged(slot);
            if (!capital && !besieged) {
                Long p = PROVOKED.get(slot);
                if (p == null || now - p > PROVOKED_FOR) continue;
            }
            if (!besieged) for (Map.Entry<Long, Long> s : SILENT_UNTIL.entrySet())   // a main town's silenced sites come back when its siege ends
                if ((int) (s.getKey() >> 32) == slot && s.getValue() == Long.MAX_VALUE) s.setValue(now);
            Vec3 c = new Vec3(cd.x[slot] + .5, cd.ey[slot], cd.z[slot] + .5);
            boolean someone = false;
            for (ServerPlayer p : l.players()) if (CampaignFront.flat(CampaignIntel.playerPos(p), c) <= cd.radius[slot] + WAKE) someone = true;
            if (someone) ACTIVE.put(slot, e.getValue());
        }
    }

    private static Vec3 muzzle(CityGun g) {
        return new Vec3(g.x() + .5, g.y() + .5, g.z() + .5);
    }

    /** A players' aircraft in range, in sight from the muzzle and above its ground; keeps the current one when still good. */
    private static CiwsVsTargeting.Aim target(ServerLevel l, Vec3 m, long keep, double range) {
        CiwsVsTargeting.Aim a = CampaignCiws.pickShip(l, m, keep, range);
        if (a == null || !a.aircraft() || !aloft(l, a.pos()) || !inSight(l, m, a.pos())) return null;
        return a;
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
        HitResult hit = l.clip(new ClipContext(from, p, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(p) < 16;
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
        if (!d.enabled || !CampaignCitySiege.enabled(d)) return;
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
        ALL = new ArrayList<>();
    }
}
