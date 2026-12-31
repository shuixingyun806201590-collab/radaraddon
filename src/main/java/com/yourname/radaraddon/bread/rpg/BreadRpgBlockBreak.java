package com.yourname.radaraddon.bread.rpg;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.vehicle.wheel.TrackArmor;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.sfx.hit.HitSfxCaliber;
import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.sfx.hit.HitSfxRules;
import com.yourname.radaraddon.sfx.hit.HitSfxService;
import com.yourname.radaraddon.vs2.VsPhysics;

/**
 * BREAD-B2A 3.2a (review r4): the RPG's own block damage. Never WeaponDestruction / its service, never an
 * ExplosionEvent or level.explode, never ShipDamageEvents: a hit takes out at most 4 cells and at most 24 explosion
 * resistance (each cell costs max(resistance, 1): iron 6 -> exactly 4, obsidian none), and the blocks just go
 * (destroyBlock without drops). Custom tracks keep their support blocks and receive native track damage; a direct
 * N90M / Z90M core hit is handed to their casualty handler. Only a tagged infantry hit has a hull callback.
 */
public final class BreadRpgBlockBreak {
	public static final int MAX_CELLS = 4;
	public static final double BUDGET = 24.0;
	/** HEAT: the hit cell and up to 4 more along the flight line (5 steps). */
	public static final int HEAT_STEPS = 5;
	/** HE: the hit cell and the 3 nearest neighbours in the hit face's plane. */
	public static final int HE_NEIGHBOURS = 3;
	public static final TagKey<Block> ERA = TagKey.create(Registries.BLOCK, new ResourceLocation("radaraddon", "era"));
	public static final TagKey<Block> FENCE_ARMOR = TagKey.create(Registries.BLOCK, new ResourceLocation("radaraddon", "fencearmor"));

	private BreadRpgBlockBreak() {}

	/**
	 * Pure. Cells in order (HEAT: along the line, hit cell first; HE: hit cell, then neighbours nearest first). Returns the
	 * indices to break. HEAT stops at a blocked cell, at ERA / cage (which it takes), or when the budget runs out; HE
	 * skips what it cannot take and tries the next.
	 */
	public static List<Integer> pick(BreadRpgCell[] kind, double[] resistance, boolean heat) {
		List<Integer> out = new ArrayList<>();
		double budget = BUDGET;
		for (int i = 0; i < kind.length && out.size() < MAX_CELLS; i++) {
			BreadRpgCell k = kind[i];
			if (k == BreadRpgCell.AIR) {
				continue;
			}
			if (k == BreadRpgCell.BLOCKED) {
				if (heat) break;
				continue;
			}
			if (k == BreadRpgCell.ERA || k == BreadRpgCell.CAGE) {
				// reactive armour / slat cage: that cell goes (if anything is taken from it at all), the jet ends there
				if (heat || i == 0) out.add(i);
				if (heat) break;
				continue;
			}
			double cost = Math.max(resistance[i], 1.0);
			if (!(cost <= budget)) {
				if (heat) break;
				continue;
			}
			budget -= cost;
			out.add(i);
		}
		return out;
	}

	/** Breaks what the hit takes; returns the number of blocks removed. No hit (air burst) breaks nothing. */
	public static int apply(ServerLevel level, BlockHitResult hit, Vec3 worldDir, boolean heat) {
		return apply(level, hit, worldDir, heat, null, null);
	}

	/** Report at most one ordinary hull breach, and only after native track/core and armour handling. */
	public static int apply(ServerLevel level, BlockHitResult hit, Vec3 worldDir, boolean heat,
			java.util.function.Predicate<BlockState> critical, java.util.function.Consumer<Object> breached) {
		if (hit == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return 0;
		}
		BlockPos origin = hit.getBlockPos();
		Object ship = VsPhysics.shipAt(level, origin);
		List<BlockPos> cells = heat ? line(level, ship, origin, worldDir) : face(level, ship, origin, hit);
		BreadRpgCell[] kind = new BreadRpgCell[cells.size()];
		double[] res = new double[cells.size()];
		for (int i = 0; i < cells.size(); i++) {
			BlockPos p = cells.get(i);
			if (level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) return 0;
			BlockState s = level.getBlockState(p);
			res[i] = s.getBlock().getExplosionResistance();
			kind[i] = classify(level, p, s);
			// HE splash never damages track supports or their native running gear.
			if (!heat && i > 0 && TrackArmor.isTrack(s)) kind[i] = BreadRpgCell.BLOCKED;
		}
		List<Integer> selected = pick(kind, res, heat);
		boolean ordinary = heat && ship != null && breached != null && critical != null && kind[0] == BreadRpgCell.SOLID;
		// Inspect the selected path before any mutation. A core hit may retire the whole hull immediately.
		if (ordinary) for (int i : selected) {
			BlockState state = level.getBlockState(cells.get(i));
			if (kind[i] != BreadRpgCell.SOLID || TrackArmor.isTrack(state) || critical.test(state)) {
				ordinary = false;
				break;
			}
		}
		if (kind[0] != BreadRpgCell.AIR && kind[0] != BreadRpgCell.BLOCKED) GroundGuardCasualties.hit(level, origin);
		// A direct warhead acts on the running gear even if its support block exceeds the block-break budget.
		// Surface protection still applies; the origin is handled once, not again if pick also selects it.
		BlockState direct = level.getBlockState(origin);
		if (kind[0] == BreadRpgCell.SOLID && TrackArmor.isTrack(direct)) {
			TrackArmor.rpgImpact(level, origin, localImpact(level, ship, hit.getLocation()), heat);
		}
		int domain = ship != null && kind[0] != BreadRpgCell.AIR && !TrackArmor.isTrack(direct)
				? HitSfxService.vehicleDomain(level, VsPhysics.shipId(ship), HitSfxMaterial.STEEL) : HitSfxRules.NONE;
		Vec3 contact = domain == HitSfxRules.NONE ? null : localImpact(level, ship, hit.getLocation());
		int n = 0;
		boolean opened = false;
		for (int i : selected) {
			BlockPos p = cells.get(i);
			if (i > 0) GroundGuardCasualties.hit(level, p);
			if (TrackArmor.isTrack(level.getBlockState(p))) {
				if (heat && i > 0) TrackArmor.rpgImpact(level, p, Vec3.atCenterOf(p), true);
				continue;
			}
			if (level.destroyBlock(p, false)) {
				if (i == 0) opened = true;
				n++;
			}
		}
		if (contact != null) {
			boolean penetrated = heat && opened && kind[0] == BreadRpgCell.SOLID;
			HitSfxService.armorSound(level, contact, domain,
					penetrated ? HitSfxKind.PENETRATE : HitSfxKind.NONPEN, HitSfxCaliber.LARGE);
		}
		if (ordinary && opened) breached.accept(ship);
		return n;
	}

	/** The VS hit carries a shipyard block position but usually a world impact point. */
	private static Vec3 localImpact(ServerLevel level, Object ship, Vec3 at) {
		if (ship != null && VsPhysics.shipAt(level, BlockPos.containing(at)) == null) {
			Vec3 local = VsPhysics.pointToLocal(ship, at, false);
			if (local != null) return local;
		}
		return at;
	}

	private static BreadRpgCell classify(ServerLevel level, BlockPos p, BlockState s) {
		if (s.isAir()) return BreadRpgCell.AIR;
		if (!s.getFluidState().isEmpty() || s.getDestroySpeed(level, p) < 0 || !WeaponDestructionService.mayAlterSurface(level, p)) {
			return BreadRpgCell.BLOCKED;
		}
		if (killsAUnit(level, p, s)) return BreadRpgCell.BLOCKED;
		if (s.is(ERA)) return BreadRpgCell.ERA;
		if (s.is(FENCE_ARMOR)) return BreadRpgCell.CAGE;
		return BreadRpgCell.SOLID;
	}

	/**
	 * Review r4 (a)(b): cells whose loss alone kills a whole unit are never taken - a campaign fixed component's root block
	 * (CampaignBases.tick kills the unit when it is gone) and any cell of a fleet launcher (FleetStructure.check kills the
	 * structured launcher's unit when a part goes). Read-only queries; campaign/* and fleet/* are not changed.
	 */
	static boolean killsAUnit(ServerLevel level, BlockPos p, BlockState s) {
		if (s.getBlock() instanceof com.yourname.radaraddon.fleet.FleetPartBlock || s.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock) {
			return true;
		}
		com.yourname.radaraddon.campaign.CampaignUnit u = com.yourname.radaraddon.campaign.CampaignBases.at(level, p);
		return u != null && !u.kind.mobile() && BlockPos.containing(u.pos).equals(p);
	}

	/** Hit cell plus up to 4 steps along the flight line, in the hit block's own frame (ship cells for a ship hit). */
	private static List<BlockPos> line(ServerLevel level, Object ship, BlockPos origin, Vec3 worldDir) {
		Vec3 d = worldDir;
		if (ship != null) {
			Vec3 local = VsPhysics.directionToLocal(ship, worldDir, false);
			if (local != null) d = local;
		}
		d = d.lengthSqr() > 1e-10 ? d.normalize() : new Vec3(0, -1, 0);
		List<BlockPos> out = new ArrayList<>();
		out.add(origin);
		Vec3 c = Vec3.atCenterOf(origin);
		for (double t = 0.25; out.size() < HEAT_STEPS && t <= HEAT_STEPS + 1; t += 0.25) {
			BlockPos p = BlockPos.containing(c.add(d.scale(t)));
			if (!p.equals(out.get(out.size() - 1))) out.add(p);
		}
		return out;
	}

	/** Hit cell plus the 3 neighbours in the hit face's plane nearest the impact point. */
	private static List<BlockPos> face(ServerLevel level, Object ship, BlockPos origin, BlockHitResult hit) {
		Vec3 at = localImpact(level, ship, hit.getLocation());
		Direction.Axis axis = hit.getDirection().getAxis();
		List<BlockPos> ring = new ArrayList<>();
		for (int a = -1; a <= 1; a++) {
			for (int b = -1; b <= 1; b++) {
				if (a == 0 && b == 0) continue;
				ring.add(switch (axis) {
					case X -> origin.offset(0, a, b);
					case Y -> origin.offset(a, 0, b);
					case Z -> origin.offset(a, b, 0);
				});
			}
		}
		final Vec3 impact = at;
		ring.sort(Comparator.comparingDouble(p -> Vec3.atCenterOf(p).distanceToSqr(impact)));
		List<BlockPos> out = new ArrayList<>();
		out.add(origin);
		out.addAll(ring.subList(0, HE_NEIGHBOURS));
		return out;
	}
}
