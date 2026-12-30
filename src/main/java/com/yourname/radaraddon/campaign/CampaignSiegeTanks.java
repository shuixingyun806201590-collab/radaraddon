package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.campaign.siege.SiegeCity;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.campaign.siege.SiegeSpotCheck;
import com.yourname.radaraddon.campaign.siege.SiegeTankBoard;
import com.yourname.radaraddon.campaign.siege.SiegeTankGoal;
import com.yourname.radaraddon.campaign.siege.SiegeTankOrder;
import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import com.yourname.radaraddon.campaign.siege.SiegeTankStay;
import com.yourname.radaraddon.campaign.siege.SiegeTankTown;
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
import java.util.List;

/**
 * PL-016 S5 (4.6): the town's defending tanks during a siege. The siege glue (S3) posts the towns under siege and the director's
 * tank orders on {@link #BOARD}; once a second ({@link CampaignGroundTanks#tick}) this class
 * <ul>
 * <li>sends home (retires, hull deleted) the defenders of a town whose siege is over by the save ({@link CampaignCitySiege#running}):
 * a virtual one at once, a real hull after standing down (no targets) until no player is within {@link SiegeTankStay#UNSEEN};</li>
 * <li>posts how many are alive per town ({@link SiegeTankBoard#live}: the director's {@code liveTanks});</li>
 * <li>fills the orders it can under {@link SiegeTankPlan#CAP} (5 over every town): each new tank is an armored unit of group
 * {@link SiegeTankPlan#group}(zone) holding the sector {@link SiegeTankPlan#assign} gives it, coming in at the seed of the sector
 * {@link SiegeTankPlan#spawnSector} picks (enemy-held, no player within 60 m). An order that cannot be filled now (cap full) stays
 * for S3 to drop after 30 s.</li>
 * </ul>
 * The tanks themselves are ordinary GV-5 ground AI tanks ({@link CampaignGroundTanks}): virtual until a player is near, then built
 * on their spot; their platoon's goal is their sector's seed, where they hold and fight (players and the players' VS vehicles,
 * {@code GroundTacSense}). They run whatever {@code ground_ai} says. Owner node: the nearest node still standing (the nearest of all
 * when none stands): an anchor for the save only — the stronghold rules on {@code group ≤ -1000} keep them out of node upkeep.
 * Top-level class (event subscriber), no lambdas on the tick path.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CampaignSiegeTanks {
	/** S3 ↔ S5 (see {@link SiegeTankBoard}). */
	public static final SiegeTankBoard BOARD = new SiegeTankBoard();
	private static final CampaignSiegeSpawner SPAWNER = new CampaignSiegeSpawner();
	/** Per town: campaign clock its siege was first seen over (-1: running). */
	private static final long[] OVER_SINCE = new long[SiegeTankBoard.ZONES];
	/** Per town: its defenders hold their fire this second (siege over, some still in a player's sight). */
	private static final boolean[] STAND_DOWN = new boolean[SiegeTankBoard.ZONES];

	/** This second's players a defender may go for (alive, on the ground, not exempt): x, z, name; HN of them. */
	private static double[] HX = new double[0], HZ = new double[0];
	private static String[] HNAME = new String[0];
	private static int HN;

	static {
		java.util.Arrays.fill(OVER_SINCE, -1L);
	}

	/**
	 * PL-016 S5 (user 11-12: the defenders never moved in town): a defenders' platoon's goal - the nearest player on the ground in its
	 * town within {@link SiegeTankGoal#REACT} of its lead (kept until he moves {@link SiegeTankGoal#RETARGET} from it), else its
	 * sector's seed; null when its town is not posted. why[0] gets a short reason for the log.
	 */
	@Nullable
	static double[] platoonGoal(CampaignUnit lead, double oldX, double oldZ, String[] why) {
		var battle=CampaignCitySiege.battle(SiegeTankPlan.zoneOf(lead.group));
		if(battle!=null && battle.foe.focus>=0 && !standDown(lead)){
			var target=CampaignCitySiege.sectorsOf(battle.zone).zones.get(battle.foe.focus);
			why[0]="escort "+target.letter;
			return new double[]{target.x+.5,target.z+.5};
		}
		double[] seed = goal(lead);
		if (seed == null) {
			why[0] = "town not posted";
			return null;
		}
		SiegeTankTown t = town(lead);
		if (standDown(lead) || t == null || HN == 0) {
			why[0] = standDown(lead) ? "standing down" : "holds sector " + lead.siegeSector;
			return seed;
		}
		boolean[] may = new boolean[HN];
		for (int i = 0; i < HN; i++) {
			int s = t.sectors.at((int) Math.floor(HX[i]), (int) Math.floor(HZ[i]));
			may[i] = s >= 0 || Math.hypot(HX[i] - t.cx, HZ[i] - t.cz) <= t.radius + 32.0;
		}
		int k = SiegeTankGoal.hunt(lead.pos.x, lead.pos.z, HX, HZ, may, HN);
		if (k < 0) {
			why[0] = "holds sector " + lead.siegeSector;
			return seed;
		}
		why[0] = "goes for " + HNAME[k];
		if (!SiegeTankGoal.retarget(oldX, oldZ, HX[k], HZ[k]) && Math.hypot(oldX - seed[0], oldZ - seed[1]) > 1.0) return new double[] {oldX, oldZ};
		return new double[] {HX[k], HZ[k]};
	}

	private CampaignSiegeTanks() {
	}

	/** A town's defending tank (an armored unit of a defenders' group). */
	public static boolean siege(@Nullable CampaignUnit u) {
		return u != null && u.kind == CampaignKind.ARMOR && SiegeTankPlan.siegeGroup(u.group);
	}

	/** Any defending tank alive (ground AI runs for them even under ground_ai 0). */
	static boolean any(CampaignSavedData d) {
		for (CampaignUnit u : d.units.values()) if (siege(u) && u.alive()) return true;
		return false;
	}

	/** The goal (x, z) of a defender's sector, or null when its town is not posted. */
	@Nullable
	static double[] goal(CampaignUnit u) {
		SiegeTankTown t = BOARD.town(SiegeTankPlan.zoneOf(u.group));
		if (t == null || u.siegeSector < 0 || u.siegeSector >= t.count()) return null;
		return new double[] {t.seedX[u.siegeSector], t.seedZ[u.siegeSector]};
	}

	/** PL-016 S5 (11-12 audit): the defender's siege is over and it is waiting, out of the fight, for the players to look away. */
	static boolean standDown(@Nullable CampaignUnit u) {
		if (!siege(u)) return false;
		int z = SiegeTankPlan.zoneOf(u.group);
		return z >= 0 && z < STAND_DOWN.length && STAND_DOWN[z];
	}

	/** The posted town of a defender, or null (not posted yet: sectors still being cut after a reload, or the siege is over). */
	@Nullable
	static SiegeTankTown town(CampaignUnit u) {
		return BOARD.town(SiegeTankPlan.zoneOf(u.group));
	}

	/** The campaign zone whose road net a defender marches on: its town's zone (town slot i is in zone i % ZONES), not the slot. */
	static int roadZone(CampaignUnit u) {
		return CampaignCitySiege.zoneOf(SiegeTankPlan.zoneOf(u.group));
	}

	/**
	 * PL-016 S5 (11-06, after a world reload: five defenders built in a row on the beach by the player's spawn, one on the water, far
	 * from the besieged town): every defender of a posted, running town that stands out of it goes back on its sector's seed, virtual
	 * ({@link CampaignGroundTanks#reanchor}), as {@link SiegeTankStay#outOfTown} says: a virtual one at once; a real hull at once only
	 * when it is too far out to have driven there, else once no player is within {@link SiegeTankStay#UNSEEN} (11-12 audit: a tank
	 * that chased a player past the edge no longer vanishes in front of him). A home out of town is moved to the seed too.
	 */
	private static void anchor(ServerLevel l, CampaignSavedData d, List<double[]> watchers) {
		for (CampaignUnit u : new ArrayList<>(d.units.values())) {
			if (!siege(u) || !u.alive() || u.retired || CityDefense.N1000.equals(u.blueprint)) continue;
			SiegeTankTown t = town(u);
			if (t == null || t.count() == 0 || !CampaignCitySiege.running(l, d, t.zone)) continue;
			int s = u.siegeSector >= 0 && u.siegeSector < t.count() ? u.siegeSector : 0;
			Vec3 seed = new Vec3(t.seedX[s], t.seedY(s), t.seedZ[s]);
			boolean real = u.live() || u.shipId != 0 || CampaignGroundTanks.building(u);
			int here = t.sectors.at((int) Math.floor(u.pos.x), (int) Math.floor(u.pos.z));
			double off = Math.hypot(u.pos.x - t.cx, u.pos.z - t.cz);
			var battle=CampaignCitySiege.battle(t.zone);
			if(battle!=null && off<=t.radius*1.02+battle.hqRadius+32)continue;
			int what = SiegeTankStay.outOfTown(here, off, t.radius, real, nearest(watchers, u.pos.x, u.pos.z));
			if (what == SiegeTankStay.BACK) {
				long wasX = Math.round(u.pos.x), wasZ = Math.round(u.pos.z);
				if (CampaignGroundTanks.reanchor(l, d, u, seed))
					RadarAddonMod.LOGGER.info("[Siege] S5 town {} defender {} was out of town at {},{} ({} m from the centre, {}): back on sector {} seed {},{}",
							t.zone, u.contact, wasX, wasZ, Math.round(off), real ? "real hull deleted" : "virtual", s,
							Math.round(seed.x), Math.round(seed.z));
				continue;
			}
			if (what == SiegeTankStay.WAIT) continue;   // out of town in a player's sight: put back once nobody is near
			int home = t.sectors.at((int) Math.floor(u.home.x), (int) Math.floor(u.home.z));
			if (!SiegeSpotCheck.inTown(home, Math.hypot(u.home.x - t.cx, u.home.z - t.cz), t.radius, false)) {
				u.home = seed;
				d.setDirty();
			}
		}
	}

	/** This second's players a defender may go for: alive, on the ground (not airborne), not exempt (creative / spectator). */
	private static void hunted(ServerLevel l, CampaignSavedData d) {
		List<ServerPlayer> ps = l.players();
		if (HX.length < ps.size()) {
			HX = new double[ps.size()];
			HZ = new double[ps.size()];
			HNAME = new String[ps.size()];
		}
		HN = 0;
		for (ServerPlayer p : ps) {
			if (p == null || !p.isAlive() || p.isSpectator() || p instanceof net.minecraftforge.common.util.FakePlayer || CampaignIntel.exempt(d, p)) continue;
			if (CampaignIntel.airborne(l, p)) continue;
			Vec3 at = CampaignIntel.playerPos(p);
			if (at == null) continue;
			HX[HN] = at.x;
			HZ[HN] = at.z;
			HNAME[HN++] = p.getGameProfile().getName();
		}
	}

	/** Every living, non-spectator player (creative too: a watcher sees a tank vanish), as (x, z). */
	private static List<double[]> watchers(ServerLevel l) {
		List<double[]> out = new ArrayList<>();
		for (ServerPlayer p : l.players()) {
			if (p == null || !p.isAlive() || p.isSpectator() || p instanceof net.minecraftforge.common.util.FakePlayer) continue;
			Vec3 at = CampaignIntel.playerPos(p);
			if (at != null) out.add(new double[] {at.x, at.z});
		}
		return out;
	}

	private static double nearest(List<double[]> pts, double x, double z) {
		double m = Double.POSITIVE_INFINITY;
		for (double[] p : pts) m = Math.min(m, Math.hypot(p[0] - x, p[1] - z));
		return m;
	}

	/** Orders already reported as waiting (one "why not" line each). */
	private static final java.util.Set<SiegeTankOrder> REPORTED = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

	/**
	 * PL-016 S3 → S5 as S3 landed (11-06: S3 queues {@link CampaignCitySiege#tankOrders} by town slot and never posts the board — the
	 * defenders' orders aged out unread, no tank ever came): post every town under siege (sectors, holders, centre, radius) and move
	 * S3's queue onto the board.
	 */
	private static void bridge(ServerLevel l, CampaignSavedData d) {
		CampaignCityData cd = CampaignCityData.get(l);
		int slots = Math.min(SiegeTankBoard.ZONES, cd.state.length);
		for (int s = 0; s < slots; s++) {
			com.yourname.radaraddon.campaign.siege.SiegeSectors sec = CampaignCitySiege.sectorsOf(s);
			if (sec == null) {
				if (!CampaignCitySiege.besieged(s) && BOARD.town(s) != null) BOARD.end(s);   // won / cleared: the defenders go
				continue;
			}
			int n = sec.zones.size();
			int[] h = new int[n];
			for (int i = 0; i < n; i++) {
				int v = CampaignCitySiege.holder(s, i);
				h[i] = v == CampaignCitySiege.NO_SIEGE ? com.yourname.radaraddon.campaign.siege.SiegeCapture.FOE : v;
			}
			SiegeTankTown posted = BOARD.town(s, sec, h, cd.x[s] + 0.5, cd.z[s] + 0.5, cd.radius[s], d.clock);
			if (posted != null) posted.level = cd.ey[s];
		}
		while (!CampaignCitySiege.tankOrders.isEmpty()) {
			CampaignSiegeTankOrder o = CampaignCitySiege.tankOrders.pollFirst();
			BOARD.order(new SiegeTankOrder(o.town, o.count, o.sector, o.at));
		}
		for (SiegeTankOrder o : BOARD.expire(d.clock)) {
			REPORTED.remove(o);
			RadarAddonMod.LOGGER.info("[Siege] town {} tanks: order x{} -> spawned 0 / dropped after 30 s: {}", o.zone, o.count, whyNot(d, o));
		}
	}

	/** Why an order is not filled now. */
	private static String whyNot(CampaignSavedData d, SiegeTankOrder o) {
		SiegeTankTown t = BOARD.town(o.zone);
		if (t == null || t.count() == 0) return CampaignCitySiege.besieged(o.zone) ? "the town's sectors are not cut yet" : "the town is not under siege";
		if (BOARD.liveTotal() >= SiegeTankPlan.CAP) return "cap full (" + BOARD.liveTotal() + "/" + SiegeTankPlan.CAP + " defenders alive)";
		if (owner(d, t.cx, t.cz) == null) return "no campaign node to anchor the tanks on";
		return "no sector to hold";
	}

    private static Vec3 focus(int slot){
        var escort=CampaignCitySiege.friendlySupport(slot);
        if(escort!=null)return escort;
        var city=CampaignCitySiege.battle(slot);
        var sectors=CampaignCitySiege.sectorsOf(slot);
        if(city==null || sectors==null || city.ours.focus<0 || city.ours.focus>=sectors.zones.size())return null;
        var z=sectors.zones.get(city.ours.focus);
        return new Vec3(z.x+.5,z.level,z.z+.5);
    }

    static Vec3 focus(ServerLevel l,Vec3 here){
        if(l.dimension()!=Level.OVERWORLD)return null;
        var towns=CampaignCityData.get(l);
        Vec3 best=null;
        double nearest=Double.POSITIVE_INFINITY;
        for(int slot=0;slot<CampaignCitySiege.MAX_SLOTS;slot++){
            if(!CampaignCitySiege.besieged(slot))continue;
            double gap=Math.hypot(here.x-towns.x[slot]-.5,here.z-towns.z[slot]-.5);
            if(gap>towns.radius[slot]+96 || gap>=nearest)continue;
            var point=focus(slot);
            if(point!=null){best=point;nearest=gap;}
        }
        return best;
    }

    static void escort(ServerLevel l,CampaignSavedData d,int slot,SiegeCity city,ServerPlayer observer){
        var sd=CampaignSiegeData.get(l);
        var tank=sd.escorts.get(slot);
        boolean active=city!=null && !city.won() && !city.lost;
        boolean heavy=active && city.ours.heavy(city);
        String team=observer==null?null:com.yourname.radaraddon.compat.taov.TaovFactionBridge.teamKey(observer);
        if(tank!=null){
            Vec3 goal=active?focus(slot):null;
            if(active && tank.present(l) && !tank.service.busy()){
                var here=com.yourname.radaraddon.vs2.VsPhysics.worldPos(
                        com.yourname.radaraddon.vs2.VsPhysics.loadedShipById(l,tank.id));
                if(CampaignIntel.inWorld(here)){
                    Vec3 next=FriendlyArmor.support(l,tank.id,tank.owner,here,null,goal);
                    tank.supportGoal(next==null?here:next,here);
                }
            }else if(goal!=null)tank.goal=BlockPos.containing(goal);
            boolean upgrade=heavy && !CityHeavy.heavy(tank.model) && (d.heavy.free(l,d,slot,"n1000") || d.heavy.free(l,d,slot,"s50"));
            var owner=observer!=null && tank.team.equals(team)?observer.getUUID():tank.owner;
            if(tank.finished(l,active && !upgrade,owner,tank.team,null)){
                sd.escorts.remove(slot);
                if(tank.lost || tank.death>=0){
                    d.heavy.lost(slot,tank.model,d.clock);d.setDirty();
                    if(active)city.ours.nextArmor=city.clock+CampaignSiegeData.frontInterval(l,slot,true,600)/20.;
                }
            }
            sd.setDirty();
            return;
        }
        if(!active || team==null || team.isBlank() || city.ours.escortCount()==0 ||
                city.clock<city.ours.nextArmor || BOARD.liveTotal()+sd.escorts.size()>=SiegeTankPlan.CAP)return;
        city.ours.nextArmor=city.clock+4;
        String model=heavy && d.heavy.free(l,d,slot,"n1000")?"n1000":
                heavy && d.heavy.free(l,d,slot,"s50")?"s50":(slot&1)==0?"n54":"ifv8";
        var bp=GroundTankSpawner.blueprint(l,model);
        if(bp==null)return;
        float yaw=(float)Math.toDegrees(Math.atan2(city.friendlyHqX-city.enemyHqX,city.enemyHqZ-city.friendlyHqZ));
        var area=new FriendlyArmorPad(l,bp,yaw);
        for(int i=0;i<3;i++){
            Vec3 from=CampaignCitySiege.pad(l,city,true);
            if(from==null || !l.hasChunkAt(BlockPos.containing(from)))return;
            BlockPos pad=CityHeavy.heavy(model)?HeavySite.near(l,from,bp,bp.localHeading()):null;
            Vec3 ground=CityHeavy.heavy(model)?(pad==null?null:Vec3.atBottomCenterOf(pad)):area.serviceBay(from);
            if(ground==null || !city.inBase((int)Math.floor(ground.x),(int)Math.floor(ground.z),true)
                    || !city.ours.free(ground.x,ground.z))continue;
            var v=new FrontTank(java.util.UUID.randomUUID(),true,observer.getUUID(),team);
            v.model=model;
            v.assembly=BlockPos.containing(ground);
            v.build=GroundTankSpawner.front(l,ground,pad==null?Math.round(yaw/90f)*90:bp.localHeading(),team,v.token,model);
            if(v.build==null)return;
            v.build.streetCheck(()->sd.siege.containsKey(slot) && (pad==null?area.stillClear(ground):
                    pad.equals(HeavySite.check(l,ground,bp,bp.localHeading(),false))));
            sd.escorts.put(slot,v);
            sd.setDirty();
            city.ours.reserve(ground.x,ground.z);
            return;
        }
    }

	/** Once a second, before the ground AI plans (CampaignGroundTanks.tick). */
	static void tick(ServerLevel l, CampaignSavedData d) {
		if (l.dimension() != Level.OVERWORLD) return;
        var sd=CampaignSiegeData.get(l);
        for(int slot:List.copyOf(sd.escorts.keySet()))if(!sd.siege.containsKey(slot))
            escort(l,d,slot,null,null);
		bridge(l, d);
		hunted(l, d);
		List<double[]> watchers = watchers(l);
		anchor(l, d, watchers);
		boolean[] running = new boolean[SiegeTankBoard.ZONES];
		for (int z = 0; z < running.length; z++) {
			// Use the existing safe stand-down and retirement path for physical and virtual defenders.
			running[z] = CampaignCitySiege.running(l, d, z) && CampaignNuke.phase(l,z)==0;
			if (running[z]) OVER_SINCE[z] = -1;
		}
		java.util.Arrays.fill(STAND_DOWN, false);
		int[] live = new int[SiegeTankBoard.ZONES];
		for (CampaignUnit u : new ArrayList<>(d.units.values())) {
			if (!siege(u) || !u.alive()) continue;
			int zone = SiegeTankPlan.zoneOf(u.group);
			// PL-016 S5 (11-12 audit): over by the save (won, stopped, city_siege off, the town gone), not by the board going stale - a
			// reload's slow sector cut no longer sends a running siege's tanks home; and no hull vanishes in a player's sight
			if (!running[zone]) {
				if (OVER_SINCE[zone] < 0) {
					OVER_SINCE[zone] = d.clock;
					RadarAddonMod.LOGGER.info("[Siege] S5 town {} siege over: its defenders hold fire and leave once no player is within {} m (at most {} s)",
							zone, Math.round(SiegeTankStay.UNSEEN), SiegeTankStay.STAND_DOWN_MAX / 20);
				}
				boolean real = u.shipId != 0 || CampaignGroundTanks.building(u);
				double gap = nearest(watchers, u.pos.x, u.pos.z);
				if (SiegeTankStay.leave(real, gap, d.clock - OVER_SINCE[zone])) {
					CampaignGroundTanks.retire(l, d, u);   // a hull with a player aboard waits for the player to get off
					if (u.retired) RadarAddonMod.LOGGER.info("[Siege] S5 town {} defender {} sent home: the siege is over ({}, nearest player {} m)", zone,
							u.contact, real ? "hull deleted" : "virtual", Double.isFinite(gap) ? Math.round(gap) : -1);
					else STAND_DOWN[zone] = true;
				} else STAND_DOWN[zone] = true;
				continue;
			}
			live[zone]++;
		}
		BOARD.live(live);
        OperationBoard motorBoard=OperationBoard.get(l);
        if(CampaignCitySiege.motorized(l,motorBoard.active()))motorBoard.countMotor(d);
        if(CampaignCitySiege.mechanized(l,motorBoard.active()) || CampaignCitySiege.bionic(l,motorBoard.active()))motorBoard.countGuards(d);
		if (d.clock % 200 == 0) {   // user 11-12 ("they do not move in town"): every 10 s, what each defender is doing and what holds it
			for (CampaignUnit u : d.units.values()) {
				if (!siege(u) || !u.alive()) continue;
				RadarAddonMod.LOGGER.info("[Siege] S5 town {} {} {}: {}", SiegeTankPlan.zoneOf(u.group), u.blueprint, u.contact, CampaignGroundTanks.siegeStatus(l, u));
			}
		}
		for (SiegeTankOrder o : new ArrayList<>(BOARD.pending())) {
			if (running[o.zone]) continue;   // a town whose siege is over gets no new tanks (they would only be sent home)
			BOARD.take(o);
			REPORTED.remove(o);
			RadarAddonMod.LOGGER.info("[Siege] town {} tanks: order x{} -> spawned 0 / dropped: the siege is over", o.zone, o.count);
		}
		if (BOARD.pending().isEmpty()) return;
		int[][] already = new int[SiegeTankBoard.ZONES][];
        int activeTown=motorBoard.active();
        SPAWNER.level=l;
        SPAWNER.activeTown=activeTown;
        SPAWNER.defense=motorBoard.defense(activeTown);
        SPAWNER.nReady=motorBoard.guardReady(0,d.clock);
        SPAWNER.zReady=motorBoard.guardReady(1,d.clock);
        SPAWNER.tankReady=motorBoard.motorWait(d.clock,0)==0;
        SPAWNER.ifvReady=motorBoard.motorWait(d.clock,1)==0;
        SPAWNER.live=activeTown<0?0:BOARD.liveTanks(activeTown);
		for (CampaignUnit u : d.units.values()) {
			if (!siege(u) || !u.alive() || u.siegeSector < 0) continue;
            int zone = SiegeTankPlan.zoneOf(u.group);
			SiegeTankTown t = BOARD.town(zone);
			if (t == null || u.siegeSector >= t.count()) continue;
			if (already[zone] == null) already[zone] = new int[t.count()];
			already[zone][u.siegeSector]++;
		}
		List<double[]> players = new ArrayList<>();
		for (ServerPlayer p : l.players()) {
			if (p == null || !p.isAlive() || CampaignIntel.exempt(d, p) || p instanceof net.minecraftforge.common.util.FakePlayer) continue;
			Vec3 at = CampaignIntel.playerPos(p);
			if (at != null) players.add(new double[] {at.x, at.z});
		}
		double[] px = new double[players.size()], pz = new double[players.size()];
		for (int i = 0; i < px.length; i++) {
			px[i] = players.get(i)[0];
			pz[i] = players.get(i)[1];
		}
		List<SiegeTankOrder> before = new ArrayList<>(BOARD.pending());
		int[] liveBefore = new int[SiegeTankBoard.ZONES];
		for (int z = 0; z < SiegeTankBoard.ZONES; z++) liveBefore[z] = BOARD.liveTanks(z);
		SPAWNER.d = d;
		try {
			// A neutral start has no held spawn sector. Use a headquarters pad instead.
			for(var o:before){
				var battle=CampaignCitySiege.battle(o.zone);
				if(battle==null)continue;
				BOARD.take(o);
				var town=BOARD.town(o.zone);
				if(town==null || BOARD.liveTotal()+sd.escorts.size()>=SiegeTankPlan.CAP || battle.foe.escortCount()==0)continue;
                if(SPAWNER.activeTown!=o.zone){
                    SPAWNER.activeTown=o.zone;
                    SPAWNER.defense=CampaignCitySiege.defense(l,o.zone);
                    SPAWNER.live=live[o.zone];
                    SPAWNER.nReady=SPAWNER.zReady=SPAWNER.tankReady=SPAWNER.ifvReady=true;
                    for(var unit:d.units.values())if(siege(unit) && unit.alive() && SiegeTankPlan.zoneOf(unit.group)==o.zone){
                        if(CityDefense.IFV.equals(unit.blueprint))SPAWNER.ifvReady=false;
                        else if(CityDefense.N54.equals(unit.blueprint))SPAWNER.tankReady=false;
                        else if(CityDefense.Z90.equals(unit.blueprint))SPAWNER.zReady=false;
                        else SPAWNER.nReady=false;
                    }
                }
				if(SPAWNER.spawn(town,battle.foe.focus,battle.foe.focus)){
					live[o.zone]++;
					BOARD.live(live);
				}
			}
            SiegeTankPlan.consume(BOARD, already, px, pz, px.length, SPAWNER);
        } finally {
            SPAWNER.d = null;
            SPAWNER.level=null;
            SPAWNER.activeTown=-1;
            SPAWNER.defense=null;
        }
		for (SiegeTankOrder o : before) {
			if (BOARD.pending().contains(o)) {
				if (REPORTED.add(o)) RadarAddonMod.LOGGER.info("[Siege] town {} tanks: order x{} -> spawned 0 / waiting: {}", o.zone, o.count, whyNot(d, o));
				continue;
			}
			REPORTED.remove(o);
			int k = BOARD.liveTanks(o.zone) - liveBefore[o.zone];
            if(k>0&&CampaignCitySiege.motorized(l,o.zone))motorBoard.countMotor(d);
            if(k>0&&(CampaignCitySiege.mechanized(l,o.zone)||CampaignCitySiege.bionic(l,o.zone)))motorBoard.countGuards(d);
			liveBefore[o.zone] = BOARD.liveTanks(o.zone);
			RadarAddonMod.LOGGER.info("[Siege] town {} tanks: order x{} -> spawned {}{} (alive {}/{}; virtual until a player is within 800 m, then built on the spot)",
					o.zone, o.count, k, k < o.count ? " / " + (BOARD.liveTotal() >= SiegeTankPlan.CAP ? "cap " + SiegeTankPlan.CAP : "no clear way in") : "",
					BOARD.liveTotal(), SiegeTankPlan.CAP);
		}
	}

	/** The node nearest (x, z) still standing; the nearest of all when none stands; null with no nodes. */
	@Nullable
	static CampaignNode owner(CampaignSavedData d, double x, double z) {
		CampaignNode best = null, any = null;
		double bd = Double.POSITIVE_INFINITY, ad = Double.POSITIVE_INFINITY;
		for (CampaignNode n : d.nodes.values()) {
			double dist = Math.hypot(n.pos.x - x, n.pos.z - z);
			if (dist < ad) {
				ad = dist;
				any = n;
			}
			if (!n.disabled && dist < bd) {
				bd = dist;
				best = n;
			}
		}
		return best != null ? best : any;
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload e) {
		if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) clearAll();
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		clearAll();
	}

	private static void clearAll() {
		BOARD.clear();
		REPORTED.clear();
		com.yourname.radaraddon.campaign.siege.SiegeSightings.clear();   // GV-21 shared vision
		java.util.Arrays.fill(OVER_SINCE, -1L);
		java.util.Arrays.fill(STAND_DOWN, false);
		HN = 0;
	}
}
