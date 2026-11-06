package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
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

	/** Once a second, before the ground AI plans (CampaignGroundTanks.tick). */
	static void tick(ServerLevel l, CampaignSavedData d) {
		if (l.dimension() != Level.OVERWORLD) return;
		int[] live = new int[SiegeTankBoard.ZONES];
		for (CampaignUnit u : new ArrayList<>(d.units.values())) {
			if (!siege(u) || !u.alive()) continue;
			int zone = SiegeTankPlan.zoneOf(u.group);
			if (BOARD.stale(zone, d.clock)) {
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
		SPAWNER.d = d;
		int made = SiegeTankPlan.consume(BOARD, already, px, pz, px.length, SPAWNER);
		SPAWNER.d = null;
		for (SiegeTankOrder o : before) {
			if (BOARD.pending().contains(o)) continue;
			RadarAddonMod.LOGGER.info("[Siege] S5 order {} taken (defenders alive {}/{}, {} in this second)", o, BOARD.liveTotal(), SiegeTankPlan.CAP, made);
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
		if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) BOARD.clear();
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		BOARD.clear();
	}
}
