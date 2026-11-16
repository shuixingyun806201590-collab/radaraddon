package com.yourname.radaraddon.transition;

import com.simibubi.create.content.contraptions.BlockMovementChecks;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import com.yourname.radaraddon.campaign.CampaignBases;
import com.yourname.radaraddon.campaign.CampaignGroundTanks;
import com.yourname.radaraddon.campaign.CampaignShell;
import com.yourname.radaraddon.industry.IndustryDim;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.shipyard.PlayerYardProfile;
import com.yourname.radaraddon.shipyard.ShipYardOps;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import com.yourname.radaraddon.transition.rail.CarriageMotion;
import com.yourname.radaraddon.transition.rail.RailCarriageContraption;
import com.yourname.radaraddon.transition.rail.RailCarriageEntity;
import com.yourname.radaraddon.transition.rail.RailCarriageState;
import com.yourname.radaraddon.transition.rail.RailPath;
import com.yourname.radaraddon.transition.rail.RailPathScan;
import com.yourname.radaraddon.transition.rail.RailPose;
import com.yourname.radaraddon.transition.rail.RailSelection;
import com.yourname.radaraddon.transition.rail.SlideRailBlock;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * CVBG-RAIL-1 §3.4 / §3.5: a player used a ground slide rail with an empty hand - install the ship they selected.
 * Everything here only reads (loaded chunks only): the selection, the rail line, the ship's facts, the landing pose
 * and volume; then {@link TransitionSteps#install} runs through an {@link InstallPortImpl}. Server main thread;
 * top-level class.
 */
public final class ShipToCarriage {

	private ShipToCarriage() {}

	public static TransitionOutcome install(ServerPlayer player, ServerLevel level, BlockPos groundRail) {
		RailSelection.Sel sel = RailSelection.get(player);
		Object ship = sel == null ? null : VsPhysics.shipAt(level, sel.shipRail());
		BlockState shipRail = sel == null ? null : LoadedBlocks.state(level, sel.shipRail());
		if (sel == null || ship == null || VsPhysics.shipId(ship) != sel.shipId() || shipRail == null
				|| !(shipRail.getBlock() instanceof SlideRailBlock)) {
			return tell(player, TransitionOutcome.refused(ShipEligibility.Reason.SELECTION_STALE));
		}
		if (!VS2ShipOps.deleteReady(level, ship)) {
			// §3.5-1: the old ship must be deletable now, or nothing is touched
			return tell(player, TransitionOutcome.refused(ShipEligibility.Reason.NOT_READY));
		}
		RailPath path = RailPathScan.scan(level, groundRail);
		if (path == null) {
			return tell(player, TransitionOutcome.refused(VsPhysics.isShipyardBlock(level, groundRail)
					? ShipEligibility.Reason.TARGET_ON_SHIP : ShipEligibility.Reason.RAIL_UNREADABLE));
		}
		long shipId = sel.shipId();
		BlockPos anchor = sel.shipRail().immutable();
		AABB yard = VsPhysics.localBounds(ship);
		if (yard == null) {
			return tell(player, TransitionOutcome.refused(ShipEligibility.Reason.CAPTURE_FAILED));
		}
		ShipFacts f = new ShipFacts();
		f.shipId = shipId;
		f.name = VS2ReflectionHelper.getShipSlug(ship) == null ? "" : VS2ReflectionHelper.getShipSlug(ship);
		f.targetOnShip = VsPhysics.isShipyardBlock(level, groundRail);
		f.scaled = !VS2ShipOps.hasUnitScale(ship);

		// ---- cells: read only, loaded chunks only ----
		// max edge INCLUDED (as CampaignGroundTanks.findTel): whether VS's shipAABB max is inclusive is unverified, and a
		// missed row would be deleted with the old ship; an exclusive max only costs one extra row of air
		BlockPos min = BlockPos.containing(yard.minX, yard.minY, yard.minZ);
		BlockPos max = BlockPos.containing(yard.maxX, yard.maxY, yard.maxZ);
		int[] mn = {min.getX(), min.getY(), min.getZ()}, mx = {max.getX(), max.getY(), max.getZ()};
		Set<Long> unloaded = new HashSet<>();
		for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++) {
			for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
				if (!LoadedBlocks.chunkLoaded(level, cx, cz)) {
					unloaded.add(((long) cx << 32) ^ (cz & 0xffffffffL));
				}
			}
		}
		f.unloadedChunks = unloaded.size();
		// the box itself (VS's max edge is exclusive, gate-2 review); the scan adds one harmless row of air
		f.boxVolume = (long) (Math.ceil(yard.maxX) - Math.floor(yard.minX)) * (long) (Math.ceil(yard.maxY) - Math.floor(yard.minY))
				* (long) (Math.ceil(yard.maxZ) - Math.floor(yard.minZ));
		List<BlockPos> cells = new ArrayList<>();
		Set<String> off = new LinkedHashSet<>(), coords = new LinkedHashSet<>();
		if (unloaded.isEmpty() && f.boxVolume <= ShipEligibility.MAX_BOX_VOLUME) {
			for (BlockPos p : BlockPos.betweenClosed(min, max)) {
				BlockState st = LoadedBlocks.state(level, p);
				if (st == null || st.isAir()) {
					continue;
				}
				cells.add(p.immutable());
				String id = String.valueOf(ForgeRegistries.BLOCKS.getKey(st.getBlock()));
				if (!ShipEligibility.whitelisted(id)) {
					off.add(id);
				} else if (!ShipEligibility.OWN.contains(id) && !BlockMovementChecks.isMovementAllowed(st, level, p)) {
					// what Create itself never moves (an extended vanilla piston...: review H4) does not go on a carriage
					off.add(id);
				}
				BlockEntity be = level.getBlockEntity(p);
				if (be != null && !MultiblockNbt.coordinateRefs(NbtTree.of(be.saveWithFullMetadata()),
						be instanceof IMultiBlockEntityContainer, mn, mx).isEmpty()) {
					coords.add(id);
				}
				if (cells.size() > ShipEligibility.MAX_BLOCKS) {
					break;
				}
			}
		}
		f.offWhitelist.addAll(off);
		f.coordinateRefs.addAll(coords);
		f.blockCount = cells.size();
		if (!cells.isEmpty() && cells.size() <= ShipEligibility.MAX_BLOCKS) {
			// review H2: every non-storage block entity must survive the release writer, else it could never get off
			RailCarriageContraption probe = new RailCarriageContraption();
			if (probe.fillFromShipyard(level, anchor, cells, List.of())) {
				f.notRoundTrip.addAll(BlockEntityRoundTrip.failures(probe, new BlockPos(1024, anchor.getY() + 1, 1024)));
			}
		}

		// ---- entities in the shipyard box: glue, seats and their riders allowed; anything else refuses ----
		List<SuperGlueEntity> glue = new ArrayList<>();
		List<SeatEntity> seats = new ArrayList<>();
		AABB box = yard.inflate(1.0);
		for (Entity e : level.getEntities((Entity) null, box, x -> true)) {
			if (e instanceof SuperGlueEntity g) {
				glue.add(g);
			} else if (e instanceof SeatEntity s) {
				seats.add(s);
			} else if (!(e.getVehicle() instanceof SeatEntity)) {
				f.foreignEntities++;
			}
		}

		// ---- identity (refused, not migrated, in this first version) ----
		ShipYardSavedData data = ShipYardSavedData.get(level);
		boolean bound = false;
		for (PlayerYardProfile prof : data.profiles.values()) {
			bound |= prof.isBound(shipId);
		}
		f.claimed = data.worldClaims.containsKey(shipId) || bound;
		f.insured = data.insuredLive.containsKey(shipId);
		f.aiOrSystemName = ShipYardOps.isAiOrSystemShip(ship);
		f.taovAi = AiCombatMass.isTaovAi(shipId);
		f.staticHeld = VsPhysics.isStaticHeld(shipId);
		f.campaignShell = CampaignShell.isShell(level, shipId);
		f.campaignTank = CampaignGroundTanks.byShip(shipId) != null;
		f.companions = BlueprintControlCraft.discoverCompanionShipIds(level, yard, shipId).size()
				+ (BlueprintControlCraft.isReferencedAsCompanion(level.getServer(), shipId) ? 1 : 0);

		// ---- motion and pose ----
		f.speed = VsPhysics.linearVelocity(ship).length();
		f.spinDegPerSec = Math.toDegrees(VsPhysics.angularVelocity(ship).length());
		org.joml.Quaterniond jq = VsPhysics.rotation(ship);
		double[] q0 = jq == null ? new double[] {1, 0, 0, 0} : new double[] {jq.w, jq.x, jq.y, jq.z};
		f.tiltDeg = RailPose.tilt(q0);
		Vec3 railCentre = VsPhysics.pointToWorld(ship, Vec3.atCenterOf(sel.shipRail()), false);
		int localAxis = shipRail.getValue(SlideRailBlock.AXIS) == Direction.Axis.X ? 0 : 2;
		int k = RailPose.chooseK(q0, localAxis, path.axis);
		double u = (path.axis == 0 ? groundRail.getX() : groundRail.getZ()) + 0.5;
		// the landing pose supported over the structure's whole length (RAIL-2 §3.2, card review B1)
		int[][] local = new int[cells.size()][];
		for (int i = 0; i < local.length; i++) {
			BlockPos l = cells.get(i).subtract(anchor);
			local[i] = new int[] {l.getX(), l.getY(), l.getZ()};
		}
		double[] ab = CarriageMotion.along(local, Math.max(0, k), path.axis);
		double[] pose = CarriageMotion.pose(path, Math.max(0, k), u, ab[0], ab[1]);
		double[] q1 = {pose[3], pose[4], pose[5], pose[6]};
		double[] e1 = {pose[0], pose[1], pose[2]};
		f.installDistance = railCentre == null ? Double.MAX_VALUE
				: railCentre.distanceTo(new Vec3(e1[0] + 0.5, e1[1] + 0.5, e1[2] + 0.5));
		f.mass = VsPhysics.inertiaMassOrNaN(ship);
		f.forbiddenPlace = IndustryDim.is(level) || CampaignBases.at(level, groundRail) != null;

		// ---- landing volume: every cell of the structure on the rail is free (own rails excepted), no other carriage ----
		boolean clear = railCentre != null && f.unloadedChunks == 0;
		if (clear) {
			double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
			double[] hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
			for (BlockPos p : cells) {
				BlockPos l = p.subtract(anchor);
				double[] w = RailPose.carriageWorld(e1, q1, l.getX(), l.getY(), l.getZ());
				for (int i = 0; i < 3; i++) {
					lo[i] = Math.min(lo[i], w[i]);
					hi[i] = Math.max(hi[i], w[i]);
				}
				BlockPos at = BlockPos.containing(w[0], w[1], w[2]);
				BlockState st = LoadedBlocks.state(level, at);
				if (st == null) {
					clear = false;
					break;
				}
				if (!st.getCollisionShape(level, at).isEmpty() && !path.isRailBlock(at.getX(), at.getY(), at.getZ())) {
					clear = false;
					break;
				}
			}
			if (clear && !cells.isEmpty()) {
				// other carriages: cell against cell (review low item - their bounding cubes would refuse a long ship on
				// a parallel rail); a landed cell centre inside another carriage's cell counts
				AABB land = new AABB(lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]).inflate(0.75);
				for (RailCarriageEntity other : level.getEntitiesOfClass(RailCarriageEntity.class, land.inflate(0.5),
						o -> o.getBoundingBox().intersects(land))) {
					if (overlaps(other, cells, anchor, e1, q1)) {
						clear = false;
						break;
					}
				}
			}
		}

		RailCarriageState st = new RailCarriageState();
		st.mode = RailCarriageState.SETTLING;
		st.settleStart = level.getGameTime();
		st.e0 = railCentre == null ? new double[3] : new double[] {railCentre.x - 0.5, railCentre.y - 0.5, railCentre.z - 0.5};
		st.q0 = q0;
		st.e1 = e1;
		st.q1 = q1;
		st.k = Math.max(0, k);
		st.u = u;
		st.v = 0.0;
		st.localAxis = localAxis;
		st.path = path;
		st.mass = f.mass;

		InstallPortImpl port = new InstallPortImpl(level, ship, f, clear, anchor, cells, glue, seats, st, yard);
		TransitionOutcome o;
		try {
			o = TransitionSteps.install(port);
		} catch (Error err) {
			RadarAddonMod.LOGGER.error("[CVBG] install of ship #{} threw an Error (handled by the transaction)", shipId, err);
			throw err;
		}
		if (o.isOk()) {
			RailSelection.clear(player);
			RadarAddonMod.LOGGER.info("[CVBG] ship #{} '{}' installed on the slide rail: {} blocks, mass {} t", shipId, f.name, cells.size(),
					Math.round(f.mass / 1000.0));
		}
		return tell(player, o);
	}

	/** Does any cell of the landing structure fall in a cell of {@code other} (its current pose)? */
	static boolean overlaps(RailCarriageEntity other, List<BlockPos> cells, BlockPos anchor, double[] e1, double[] q1) {
		RailCarriageContraption oc = other.railContraption();
		if (oc == null) {
			return true;                              // unknown contents: be safe
		}
		double[] oq = other.rotation();
		double[] inv = {oq[0], -oq[1], -oq[2], -oq[3]};
		double ox = other.getX() + 0.5, oy = other.getY() + 0.5, oz = other.getZ() + 0.5;
		for (BlockPos p : cells) {
			BlockPos l = p.subtract(anchor);
			double[] w = RailPose.carriageWorld(e1, q1, l.getX(), l.getY(), l.getZ());
			double[] r = com.yourname.radaraddon.crane.rig.CraneRigMath.rotate(inv, w[0] - ox, w[1] - oy, w[2] - oz);
			if (oc.getBlocks().containsKey(BlockPos.containing(Math.floor(r[0] + 0.5), Math.floor(r[1] + 0.5), Math.floor(r[2] + 0.5)))) {
				return true;
			}
		}
		return false;
	}

	static TransitionOutcome tell(ServerPlayer p, TransitionOutcome o) {
		if (p != null) {
			p.displayClientMessage(o.isOk() ? Component.translatable("radaraddon.slide_rail.installed").withStyle(ChatFormatting.GREEN)
					: Component.literal(o.message()).withStyle(ChatFormatting.RED), false);
		}
		return o;
	}
}
