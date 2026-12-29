package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.contest.ContestGroundPlan;
import com.yourname.radaraddon.campaign.contest.ContestGroundState;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.siege.SiegeTankStay;
import com.yourname.radaraddon.campaign.soldier.SiegeInfantry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * CZ-G (user 11-15: "把坦克和步兵接到据点争夺里面 大概是从据点连接的公路上刷出来"): a stronghold's ground counterattack. Once a second
 * ({@link CampaignGroundTanks#tick}), while the contested site fights a wave and players hold it ({@link CampaignFront#holders}):
 * <ul>
 * <li>keeps {@link ContestGroundPlan#tankCap} T-72s coming - campaign T-72 units of group {@link ContestGroundPlan#group}(site), virtual,
 * put on a road that leads to the site's node {@link ContestGroundPlan#TANK_ROAD} out ({@link ContestGroundPlan#tankSpot}); the GV-5
 * ground AI ({@link CampaignGroundTanks}) marches them in on the road net, builds them when a player comes near and fights; their
 * platoon goes for the player in the stronghold nearest its lead, else the centre ({@link #platoonGoal});</li>
 * <li>keeps {@link ContestGroundPlan#squadCap} infantry squads coming - S8 soldiers under the soldier key
 * {@link ContestGroundPlan#soldierKey}(site), spawned on the same kind of road at the farthest loaded point near a player
 * ({@link SiegeInfantry#spawnContest}), going for the stronghold's centre;</li>
 * <li>a lost tank / a broken squad frees its slot after its cooldown; each spawn is told in chat with the road's bearing.</li>
 * </ul>
 * When the wave is no longer fought (side mission, repair, captured, closed, gone) the tanks hold their fire and drive back along the
 * road; each is sent home (hull deleted) once no player is within {@link SiegeTankStay#UNSEEN} (or after
 * {@link SiegeTankStay#STAND_DOWN_MAX}); the soldiers leave at once ({@link #wantsSoldiers}). Counterattack units do not decide the
 * fight (the transport still does). State per site is not saved. Server thread; top-level (event subscriber), no lambdas on the tick path.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CampaignContestGround {
    private static final Map<Integer, ContestGroundState> STATE = new HashMap<>();
    /** This second's players in the fought site (x, z, name): the platoon goals' targets. */
    private static int holdSite = -1, holdN;
    private static double[] holdX = new double[0], holdZ = new double[0];
    private static String[] holdName = new String[0];
    /** Soldiers per counterattack squad (SoldierRoster.squad trims it to 3 + players, at most 6). */
    static final int SQUAD = 6;
    /** Ticks between two "no road / no place" log lines of a site. */
    static final long LOG_GAP = 60 * 20;

    private CampaignContestGround() {}

    /** A stronghold's counterattack T-72. */
    public static boolean contest(@Nullable CampaignUnit u) {
        return u != null && u.kind == CampaignKind.ARMOR && ContestGroundPlan.contestGroup(u.group);
    }

    /** Any counterattack T-72 alive (the ground AI runs for them even under ground_ai 0). */
    static boolean any(CampaignSavedData d) {
        for (CampaignUnit u : d.units.values()) if (contest(u) && u.alive()) return true;
        return false;
    }

    @Nullable
    static CampaignSite site(CampaignSavedData d, int id) {
        if (id < 0) return null;
        for (CampaignSite s : d.sites) if (s.id == id) return s;
        return null;
    }

    /** The site fights a wave now (its counterattack comes on). */
    static boolean fighting(@Nullable CampaignSite s) {
        return s != null && s.state == CampaignSite.CONTESTED && s.phase == CampaignSite.WAVE;
    }

    /** A counterattack T-72 whose site no longer fights its wave: it holds its fire and drives back. */
    static boolean standDown(CampaignSavedData d, @Nullable CampaignUnit u) {
        return contest(u) && !fighting(site(d, ContestGroundPlan.siteOf(u.group)));
    }

    /** The zone whose road net a counterattack T-72 marches on: its site's. */
    static int zone(CampaignSavedData d, CampaignUnit u) {
        CampaignSite s = site(d, ContestGroundPlan.siteOf(u.group));
        return s != null ? s.zone : CampaignRuntime.zoneOf(d, u.node);
    }

    /** A stronghold's soldier stays while its site fights a wave (SiegeInfantry.wanted). */
    public static boolean wantsSoldiers(ServerLevel l, int site) {
        return fighting(site(CampaignSavedData.get(l), site));
    }

    /**
     * A counterattack platoon's goal (x, z): the player in the stronghold nearest its lead (kept while he stays within
     * {@link ContestGroundPlan#RETARGET}), else the stronghold's centre; back to its road spot once the wave is over; null (held where it
     * is) when the site is gone. why[0] gets a short reason for the log.
     */
    @Nullable
    static double[] platoonGoal(CampaignSavedData d, CampaignUnit lead, double oldX, double oldZ, String[] why) {
        CampaignSite s = site(d, ContestGroundPlan.siteOf(lead.group));
        if (s == null || s.state != CampaignSite.CONTESTED) {
            why[0] = "site over";
            return new double[] {lead.home.x, lead.home.z};
        }
        if (s.phase != CampaignSite.WAVE) {
            why[0] = "wave over: back down the road";
            return new double[] {lead.home.x, lead.home.z};
        }
        int n = holdSite == s.id ? holdN : 0;
        double[] g = ContestGroundPlan.goal(lead.pos.x, lead.pos.z, holdX, holdZ, n, s.pos.x, s.pos.z, oldX, oldZ);
        int k = (int) g[2];
        why[0] = k >= 0 && k < n ? "goes for " + holdName[k] : "drives on the stronghold";
        return new double[] {g[0], g[1]};
    }

    /** Once a second (CampaignGroundTanks.tick). */
    static void tick(ServerLevel l, CampaignSavedData d) {
        if (l.dimension() != Level.OVERWORLD) return;
        holdSite = -1;
        holdN = 0;
        java.util.Set<Integer> standing = standDowns(l, d);
        CampaignSite s = CampaignFront.current(d);
        // forget a site that is over once none of its tanks is left (their stand-down clock lives here)
        for (Iterator<Map.Entry<Integer, ContestGroundState>> it = STATE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, ContestGroundState> e = it.next();
            CampaignSite o = site(d, e.getKey());
            if ((o == null || o.state != CampaignSite.CONTESTED) && !standing.contains(e.getKey())) {
                it.remove();
                SiegeInfantry.clear(ContestGroundPlan.soldierKey(e.getKey()));   // its soldiers' memory (they themselves left with the wave)
            }
        }
        if (!fighting(s)) return;
        CampaignAirdrop.consider(l, d, s);
        List<ServerPlayer> in = CampaignFront.holders(l, d, s);
        holdSite = s.id;
        holdN = in.size();
        if (holdX.length < holdN) {
            holdX = new double[holdN];
            holdZ = new double[holdN];
            holdName = new String[holdN];
        }
        for (int i = 0; i < holdN; i++) {
            Vec3 p = CampaignIntel.playerPos(in.get(i));
            holdX[i] = p.x;
            holdZ[i] = p.z;
            holdName[i] = in.get(i).getGameProfile().getName();
        }
        if (in.isEmpty()) return;   // as the aircraft slots: nobody holds it, nobody is sent
        ContestGroundState st = STATE.get(s.id);
        if (st == null) {
            st = new ContestGroundState();
            STATE.put(s.id, st);
        }
        if (st.wave != s.wave) st.newWave(s.wave);
        tanks(l, d, s, st);
        squads(l, d, s, st);
    }

    // ------------------------------------------------------------------ tanks

    private static void tanks(ServerLevel l, CampaignSavedData d, CampaignSite s, ContestGroundState st) {
        int group = ContestGroundPlan.group(s.id), alive = 0;
        for (CampaignUnit u : d.units.values()) if (u.kind == CampaignKind.ARMOR && u.group == group && u.alive()) alive++;
        if (st.lastTanks < 0) st.lastTanks = alive;
        for (int k = alive; k < st.lastTanks; k++) st.tankCooldowns.add(d.clock + ContestGroundPlan.tankCooldown(s.wave, s.fast));
        st.lastTanks = alive;
        int free = ContestGroundPlan.tankCap(s.wave, s.failures) - alive - ContestGroundState.running(st.tankCooldowns, d.clock);
        if (free <= 0) return;
        RoadLine r = road(l, d, s, st);
        if (r == null) return;
        List<double[]> players = players(l, d);
        double[] px = new double[players.size()], pz = new double[players.size()];
        for (int i = 0; i < px.length; i++) {
            px[i] = players.get(i)[0];
            pz[i] = players.get(i)[1];
        }
        int i = ContestGroundPlan.tankSpot(r.x, r.z, r.n, s.pos.x, s.pos.z, px, pz, px.length);
        if (i < 0) {
            if (d.clock - st.lastSpotLog >= LOG_GAP) {
                st.lastSpotLog = d.clock;
                RadarAddonMod.LOGGER.info("[Contest] site {} wave {}: no tank spot on its road (shorter than {} m, or players all along it)", s.id, s.wave,
                        Math.round(ContestGroundPlan.TANK_ROAD_MIN));
            }
            return;
        }
        CampaignNode owner = owner(d, s);
        if (owner == null) return;
        double[] along = ContestGroundPlan.along(r.x, r.z, r.n, ContestGroundPlan.fromStart(r.x, r.z, r.n, s.pos.x, s.pos.z));
        Vec3 first = null;
        for (int k = 0; k < free; k++) {
            int j = ContestGroundPlan.at(along, along[i] + 15.0 * k);   // a column down the road, 15 m apart
            Vec3 at = new Vec3(r.x[j] + 0.5, r.y[j], r.z[j] + 0.5);
            if (first == null) first = at;
            CampaignUnit u = CampaignRuntime.newUnit(d, owner, CampaignKind.ARMOR, at);
            u.group = group;
            u.home = at;   // where it goes back to once the wave is over
            u.task = "PATROL";
            RadarAddonMod.LOGGER.info("[Contest] site {} wave {}: N90M {} on the road at {} {} ({} m out, virtual until a player is near)", s.id, s.wave, u.contact,
                    (int) at.x, (int) at.z, Math.round(along[j]));
        }
        st.lastTanks = alive + free;
        st.sent++;
        d.setDirty();
        tell(l, "§c[战役] 据点 #" + s.id + "：敌方坦克 ×" + free + " 从" + CampaignFront.bearing(s, first) + "面公路开来。");
    }

    /** The node a counterattack T-72 is owned by (an anchor for the save): the site zone's nearest standing node, else any nearest. */
    @Nullable
    private static CampaignNode owner(CampaignSavedData d, CampaignSite s) {
        CampaignNode best = null;
        for (CampaignNode n : d.nodes.values()) {
            if (n.disabled || n.zone != s.zone || n.id == s.node) continue;
            if (best == null || CampaignFront.flat(n.pos, s.pos) < CampaignFront.flat(best.pos, s.pos)) best = n;
        }
        return best != null ? best : CampaignSiegeTanks.owner(d, s.pos.x, s.pos.z);
    }

    // ------------------------------------------------------------------ infantry

    /** Spend one ordinary squad slot. Deploy on the first station second, board on the second. */
    static void airlift(ServerLevel l,CampaignSavedData d,CampaignSite s,CampaignUnit t){
        if(!"default:ch53-lift".equals(t.blueprint) || !t.live() || !fighting(s))return;
        ContestGroundState st=STATE.get(s.id);
        if(st==null || st.wave!=s.wave || st.squads.size()+ContestGroundState.running(st.squadCooldowns,d.clock)>=ContestGroundPlan.squadCap(s.wave))return;
        Object body=com.yourname.radaraddon.vs2.VsPhysics.loadedShipById(l,t.shipId);
        if(body==null)return;
        var flight=com.yourname.radaraddon.compat.taov.TaovAirFlightBridge.flightBlock(l,body);
        if(flight==null)return;
        var origin=flight.north(5);
        if(s.hover==0){CabinRopes.deploy(l,body,origin,true);return;}
        int key=ContestGroundPlan.soldierKey(s.id);
        int q=SiegeInfantry.cabin(l,key,s.pos,t.shipId,origin,SQUAD);
        if(q<0){CabinRopes.deploy(l,body,origin,false);return;}
        st.squads.add(q);st.sent++;
        tell(l,"§c[战役] 据点 #"+s.id+" · 运输机正在放下步兵");
    }

    private static void squads(ServerLevel l, CampaignSavedData d, CampaignSite s, ContestGroundState st) {
        int key = ContestGroundPlan.soldierKey(s.id);
        for (Iterator<Integer> it = st.squads.iterator(); it.hasNext(); ) {
            int q = it.next();
            if (SiegeInfantry.aliveInSquad(key, q) >= ContestGroundPlan.SQUAD_MIN_ALIVE) continue;
            it.remove();
            st.squadCooldowns.add(d.clock + ContestGroundPlan.squadCooldown(s.fast));
        }
        int free = ContestGroundPlan.squadCap(s.wave) - st.squads.size() - ContestGroundState.running(st.squadCooldowns, d.clock);
        if (free <= 0) return;
        CampaignUnit transport=s.transport==null?null:d.units.get(s.transport);
        if(free==1 && transport!=null && transport.alive() && "default:ch53-lift".equals(transport.blueprint)
            && s.hover<=20 && d.clock-transport.born<1800)return;
        RoadLine r = road(l, d, s, st);
        if (r == null) return;
        int[] idx = ContestGroundPlan.squadSpots(r.x, r.z, r.n, s.pos.x, s.pos.z);
        int[] xs = new int[idx.length], ys = new int[idx.length], zs = new int[idx.length];
        for (int k = 0; k < idx.length; k++) {
            xs[k] = r.x[idx[k]];
            ys[k] = r.y[idx[k]];
            zs[k] = r.z[idx[k]];
        }
        int[] why = new int[SiegeInfantry.WHY.length];
        int q = SiegeInfantry.spawnContest(l, key, xs, ys, zs, idx.length, s.pos.x, s.pos.z, SQUAD, why);
        if (q < 0) {
            if (d.clock - st.lastSquadLog >= LOG_GAP) {
                st.lastSquadLog = d.clock;
                StringBuilder b = new StringBuilder();
                for (int k = 0; k < why.length; k++) if (why[k] > 0) b.append(b.length() == 0 ? "" : ", ").append(SiegeInfantry.WHY[k]).append(' ').append(why[k]);
                RadarAddonMod.LOGGER.info("[Contest] site {} wave {}: no place for an infantry squad on its road ({} points; turned down: {})", s.id, s.wave, idx.length,
                        b.length() == 0 ? "-" : b);
            }
            return;
        }
        st.squads.add(q);
        st.sent++;
        int at = idx.length == 0 ? 0 : idx[0];
        tell(l, "§c[战役] 据点 #" + s.id + "：敌方步兵一个班从" + CampaignFront.bearing(s, new Vec3(r.x[at], 0, r.z[at])) + "面公路摸过来。");
    }

    // ------------------------------------------------------------------ roads

    /**
     * The road the next unit of the site comes in on: one of the roads of the site's node (built, being built, or retired when the node
     * went - the pavement stays), turned through by wave and units sent; null (logged once a minute) when its node has none.
     */
    @Nullable
    private static RoadLine road(ServerLevel l, CampaignSavedData d, CampaignSite s, ContestGroundState st) {
        RoadGraph g = CampaignRoadQuery.graph(l, s.zone);
        List<RoadEdge> roads = new ArrayList<>();
        if (g != null)
            for (RoadEdge e : g.edges)
                if ((e.a == s.node || e.b == s.node) && e.points() >= 2
                        && (e.state == RoadEdge.BUILT || e.state == RoadEdge.BUILDING || e.state == RoadEdge.RETIRED)) roads.add(e);
        int k = ContestGroundPlan.pickRoad(roads.size(), s.wave, st.sent);
        if (k < 0) {
            if (d.clock - st.lastRoadLog >= LOG_GAP) {
                st.lastRoadLog = d.clock;
                RadarAddonMod.LOGGER.info("[Contest] site {} (node {}, zone {}): no road leads to its node - no ground counterattack", s.id, s.node, s.zone);
            }
            return null;
        }
        RoadLine line = CampaignRoadQuery.centerline(roads.get(k));
        return line == null || line.n < 2 ? null : line;
    }

    // ------------------------------------------------------------------ standing down

    /**
     * Counterattack T-72s whose site no longer fights its wave: each is sent home once no player is within {@link SiegeTankStay#UNSEEN}
     * (a virtual one at once), or after {@link SiegeTankStay#STAND_DOWN_MAX} (a hull with a player aboard waits for him to get off).
     */
    private static java.util.Set<Integer> standDowns(ServerLevel l, CampaignSavedData d) {
        java.util.Set<Integer> standing = new java.util.HashSet<>();
        List<double[]> watchers = null;
        for (CampaignUnit u : new ArrayList<>(d.units.values())) {
            if (!contest(u) || !u.alive()) continue;
            int id = ContestGroundPlan.siteOf(u.group);
            CampaignSite s = site(d, id);
            if (fighting(s)) continue;
            standing.add(id);
            ContestGroundState st = STATE.get(id);
            if (st == null) {
                st = new ContestGroundState();
                STATE.put(id, st);
            }
            if (st.overSince < 0) {
                st.overSince = d.clock;
                RadarAddonMod.LOGGER.info("[Contest] site {} wave over: its counterattack tanks hold fire, drive back and leave once no player is within {} m",
                        id, Math.round(SiegeTankStay.UNSEEN));
            }
            if (watchers == null) watchers = watchers(l);
            boolean real = u.shipId != 0 || CampaignGroundTanks.building(u);
            double gap = Double.POSITIVE_INFINITY;
            for (double[] w : watchers) gap = Math.min(gap, Math.hypot(w[0] - u.pos.x, w[1] - u.pos.z));
            if (!SiegeTankStay.leave(real, gap, d.clock - st.overSince)) continue;
            CampaignGroundTanks.retire(l, d, u);
            if (u.retired) RadarAddonMod.LOGGER.info("[Contest] site {} counterattack tank {} sent home ({}, nearest player {} m)", id, u.contact,
                    real ? "hull deleted" : "virtual", Double.isFinite(gap) ? Math.round(gap) : -1);
        }
        // a site that fights again (the next wave) starts its stand-down clock over
        for (Map.Entry<Integer, ContestGroundState> e : STATE.entrySet()) if (fighting(site(d, e.getKey()))) e.getValue().overSince = -1;
        return standing;
    }

    /** Players a counterattack unit may meet (alive, not exempt): x, z. */
    private static List<double[]> players(ServerLevel l, CampaignSavedData d) {
        List<double[]> out = new ArrayList<>();
        for (ServerPlayer p : l.players()) {
            if (p == null || !p.isAlive() || CampaignIntel.exempt(d, p) || p instanceof net.minecraftforge.common.util.FakePlayer) continue;
            Vec3 at = CampaignIntel.playerPos(p);
            if (at != null) out.add(new double[] {at.x, at.z});
        }
        return out;
    }

    /** Anyone who could see a hull vanish (every non-spectator player, creative included): x, z. */
    private static List<double[]> watchers(ServerLevel l) {
        List<double[]> out = new ArrayList<>();
        for (ServerPlayer p : l.players()) {
            if (p == null || p.isSpectator() || p instanceof net.minecraftforge.common.util.FakePlayer) continue;
            Vec3 at = CampaignIntel.playerPos(p);
            if (at != null) out.add(new double[] {at.x, at.z});
        }
        return out;
    }

    private static void tell(ServerLevel l, String text) {
        if (l.getServer() != null) l.getServer().getPlayerList().broadcastSystemMessage(Component.literal(text), false);
    }

    // ------------------------------------------------------------------ lifecycle

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) clearAll();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent e) {
        clearAll();
    }

    private static void clearAll() {
        STATE.clear();
        CampaignAirdrop.clear();
        holdSite = -1;
        holdN = 0;
    }
}
