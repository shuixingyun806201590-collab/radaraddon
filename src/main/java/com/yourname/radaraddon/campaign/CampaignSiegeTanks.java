package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.siege.SiegeSpotCheck;
import com.yourname.radaraddon.campaign.siege.SiegeTankBoard;
import com.yourname.radaraddon.campaign.siege.SiegeTankOrder;
import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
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
 * <li>sends home (retires, hull deleted) the defenders of a town no longer under siege ({@link SiegeTankBoard#stale});</li>
 * <li>posts how many are alive per town ({@link SiegeTankBoard#live}: the director's {@code liveTanks});</li>
 * <li>fills the orders it can under {@link SiegeTankPlan#CAP} (5 over every town): each new tank is a campaign T-72 of group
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

	private CampaignSiegeTanks() {
	}

	/** A town's defending tank (a campaign T-72 of a defenders' group). */
	public static boolean siege(@Nullable CampaignUnit u) {
		return u != null && u.kind == CampaignKind.T72 && SiegeTankPlan.siegeGroup(u.group);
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
	 * from the besieged town): every defender of a posted town that stands out of it ({@link SiegeSpotCheck#inTown}) goes back on its
	 * sector's seed, virtual ({@link CampaignGroundTanks#reanchor}); a home out of town is moved there too. Logged once per move.
	 */
	private static void anchor(ServerLevel l, CampaignSavedData d) {
		for (CampaignUnit u : new ArrayList<>(d.units.values())) {
			if (!siege(u) || !u.alive() || u.retired) continue;
			SiegeTankTown t = town(u);
			if (t == null || t.count() == 0) continue;
			int s = u.siegeSector >= 0 && u.siegeSector < t.count() ? u.siegeSector : 0;
			Vec3 seed = new Vec3(t.seedX[s], t.sectors.zones.get(s).level + 1.0, t.seedZ[s]);
			boolean real = u.live() || u.shipId != 0;
			int here = t.sectors.at((int) Math.floor(u.pos.x), (int) Math.floor(u.pos.z));
			double off = Math.hypot(u.pos.x - t.cx, u.pos.z - t.cz);
			if (!SiegeSpotCheck.inTown(here, off, t.radius, real)) {
				long wasX = Math.round(u.pos.x), wasZ = Math.round(u.pos.z);
				if (CampaignGroundTanks.reanchor(l, d, u, seed))
					RadarAddonMod.LOGGER.info("[Siege] S5 town {} defender T-72 {} was out of town at {},{} ({} m from the centre, {}): back on sector {} seed {},{}",
							t.zone, u.contact, wasX, wasZ, Math.round(off), real ? "real hull deleted" : "virtual", s,
							Math.round(seed.x), Math.round(seed.z));
				continue;
			}
			int home = t.sectors.at((int) Math.floor(u.home.x), (int) Math.floor(u.home.z));
			if (!SiegeSpotCheck.inTown(home, Math.hypot(u.home.x - t.cx, u.home.z - t.cz), t.radius, false)) {
				u.home = seed;
				d.setDirty();
			}
		}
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
			BOARD.town(s, sec, h, cd.x[s] + 0.5, cd.z[s] + 0.5, cd.radius[s], d.clock);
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

	/** Once a second, before the ground AI plans (CampaignGroundTanks.tick). */
	static void tick(ServerLevel l, CampaignSavedData d) {
		if (l.dimension() != Level.OVERWORLD) return;
		bridge(l, d);
		anchor(l, d);
		int[] live = new int[SiegeTankBoard.ZONES];
		for (CampaignUnit u : new ArrayList<>(d.units.values())) {
			if (!siege(u) || !u.alive()) continue;
			int zone = SiegeTankPlan.zoneOf(u.group);
			if (!CampaignCitySiege.besieged(zone) && BOARD.stale(zone, d.clock)) {
				CampaignGroundTanks.retire(l, d, u);   // a hull with a player aboard waits for the player to get off
				if (u.retired) RadarAddonMod.LOGGER.info("[Siege] S5 zone {} defender T-72 {} sent home: the siege is over", zone, u.contact);
				continue;
			}
			live[zone]++;
		}
		BOARD.live(live);
		if (BOARD.pending().isEmpty()) return;
		int[][] already = new int[SiegeTankBoard.ZONES][];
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
		SiegeTankPlan.consume(BOARD, already, px, pz, px.length, SPAWNER);
		SPAWNER.d = null;
		for (SiegeTankOrder o : before) {
			if (BOARD.pending().contains(o)) {
				if (REPORTED.add(o)) RadarAddonMod.LOGGER.info("[Siege] town {} tanks: order x{} -> spawned 0 / waiting: {}", o.zone, o.count, whyNot(d, o));
				continue;
			}
			REPORTED.remove(o);
			int k = BOARD.liveTanks(o.zone) - liveBefore[o.zone];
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
		if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) {
			BOARD.clear();
			REPORTED.clear();
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		BOARD.clear();
		REPORTED.clear();
	}
}
