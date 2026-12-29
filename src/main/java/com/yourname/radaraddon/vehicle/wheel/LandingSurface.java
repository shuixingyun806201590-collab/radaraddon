package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A loaded contact, never an AABB alone. Position and normal are in world space. */
record LandingSurface(Vec3 point, WheelVec normal, WheelVec velocity, boolean water) {
	static Vec3 vec(WheelVec v) { return new Vec3(v.x, v.y, v.z); }
	static WheelVec wheel(Vec3 v) { return new WheelVec(v.x, v.y, v.z); }

	static LandingSurface wheelContact(ServerLevel level, LandingFrame f, int i) {
		WheelContact c = f.contacts()[i];
		Vec3 point = vec(c.point());
		if (!LoadedBlocks.chunkLoaded(level, BlockPos.containing(point).getX() >> 4, BlockPos.containing(point).getZ() >> 4)) return null;
		return new LandingSurface(point, c.normal(), f.surfaceVelocity(i),
				f.specs()[i].deckId() == 0 && wet(level, point));
	}

	private static boolean wet(ServerLevel level, Vec3 point) {
		var state = LoadedBlocks.state(level, BlockPos.containing(point.add(0, 0.05, 0)));
		return state != null && state.getFluidState().is(FluidTags.WATER);
	}

	/** A bounded set of vertical samples under the fuselage and gear stations, plus a leading face. */
	static LandingSurface hull(ServerLevel level, long id, LandingFrame f, AABB box) {
		Vec3 center = vec(f.body().com());
		LandingSurface hit = below(level, id, center, box);
		if (hit != null) return hit;
		int probes = 0;
		for (WheelSpec spec : f.specs()) {
			if (!spec.kind().isGear()) continue;
			hit = below(level, id, vec(f.body().toWorld(spec.anchorShip())), box);
			if (hit != null) return hit;
			if (++probes == 4) break;
		}
		// A cliff presents a horizontal face. Measure along travel, never infer a crash from speed alone.
		Vec3 v = vec(f.body().vel());
		if (v.horizontalDistanceSqr() < 4) return null;
		Vec3 dir = new Vec3(v.x, 0, v.z).normalize();
		Vec3 start = center.add(dir.scale(Math.max(box.getXsize(), box.getZsize()) * 1.5 + 1));
		var nose = WorldShipRayClip.clipShipBlock(level, id, start, center);
		if (nose == null) return null;
		var face = WorldShipRayClip.clipWorldBlock(level, nose.getLocation().subtract(dir.scale(0.35)),
				nose.getLocation().add(dir.scale(0.12)));
		if (face == null || face.isInside()) return null;
		return new LandingSurface(face.getLocation(), wheel(Vec3.atLowerCornerOf(face.getDirection().getNormal())),
				WheelVec.ZERO, wet(level, face.getLocation()));
	}

	private static LandingSurface below(ServerLevel level, long id, Vec3 column, AABB box) {
		BlockPos pos = BlockPos.containing(column);
		if (!LoadedBlocks.chunkLoaded(level, pos.getX() >> 4, pos.getZ() >> 4)) return null;
		var own = WorldShipRayClip.clipShipBlock(level, id, new Vec3(column.x, box.minY - 1, column.z),
				new Vec3(column.x, box.maxY + 1, column.z));
		if (own == null) return null;
		Vec3 point = own.getLocation(), from = point.add(0, 0.5, 0), to = point.add(0, -0.12, 0);
		var ground = WorldShipRayClip.clipWorldBlock(level, from, to);
		var liquid = WorldShipRayClip.clipFluid(level, from, to);
		if (liquid != null && (ground == null || liquid.getLocation().y >= ground.getLocation().y)) {
			var state = LoadedBlocks.state(level, liquid.getBlockPos());
			if (state != null && state.getFluidState().is(FluidTags.WATER))
				return new LandingSurface(liquid.getLocation(), WheelVec.UP, WheelVec.ZERO, true);
		}
		if (ground != null && !ground.isInside()) {
			return new LandingSurface(ground.getLocation(), wheel(Vec3.atLowerCornerOf(ground.getDirection().getNormal())),
					WheelVec.ZERO, wet(level, point));
		}
		var deck = WorldShipRayClip.clipShips(level, from, to, id);
		if (deck == null) return null;
		Object ship = VsPhysics.loadedShipById(level, deck.shipId());
		var face = WorldShipRayClip.clipShipBlock(level, deck.shipId(), from, to);
		if (ship == null || face == null || face.isInside()) return null;
		Vec3 n = VsPhysics.directionToWorld(ship, Vec3.atLowerCornerOf(face.getDirection().getNormal()), false);
		Vec3 v = VsPhysics.pointVelocity(ship, face.getLocation());
		if (n == null || v == null) return null;
		return new LandingSurface(face.getLocation(), wheel(n.normalize()), wheel(v), false);
	}
}
