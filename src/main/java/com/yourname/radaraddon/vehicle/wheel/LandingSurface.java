package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.radar.OwnAirframe;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A loaded contact, never an AABB alone. Position and normal are in world space. */
record LandingSurface(Vec3 point, WheelVec normal, WheelVec velocity, boolean water, long other) {
	static Vec3 vec(WheelVec v) { return new Vec3(v.x, v.y, v.z); }
	static WheelVec wheel(Vec3 v) { return new WheelVec(v.x, v.y, v.z); }

	static LandingSurface wheelContact(ServerLevel level, long id, LandingFrame f, int i) {
		if (f.specs()[i].deckId() > 0 && OwnAirframe.isOwn(level,id,f.specs()[i].deckId())) return null;
		WheelContact c = f.contacts()[i];
		Vec3 point = vec(c.point());
		if (!LoadedBlocks.chunkLoaded(level, BlockPos.containing(point).getX() >> 4, BlockPos.containing(point).getZ() >> 4)) return null;
		return new LandingSurface(point, c.normal(), f.surfaceVelocity(i),
				f.specs()[i].deckId() == 0 && wet(level, point), f.specs()[i].deckId());
	}

	private static boolean wet(ServerLevel level, Vec3 point) {
		var state = LoadedBlocks.state(level, BlockPos.containing(point.add(0, 0.05, 0)));
		return state != null && state.getFluidState().is(FluidTags.WATER);
	}

	/** A bounded set of vertical samples under the fuselage and gear stations. */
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
		return null;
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
				return new LandingSurface(liquid.getLocation(), WheelVec.UP, WheelVec.ZERO, true, 0);
		}
		return hardFace(level, id, from, to, ground);
	}

	/** Trace from outside in so empty corners of the bounding box cannot count as the aircraft. */
	static LandingSurface sweep(ServerLevel level, long id, AABB box, Vec3 com, WheelVec incoming, double threshold) {
		Vec3 velocity = vec(incoming);
		double speed = velocity.length();
		if (!(speed > 6) || !Double.isFinite(speed)) return null;
		Vec3 dir = velocity.normalize();
		Vec3 right = dir.horizontalDistanceSqr() < 1e-6 ? new Vec3(1,0,0) : dir.cross(new Vec3(0,1,0)).normalize();
		Vec3 up = right.cross(dir);
		Vec3 middle = box.getCenter();
		double span = .38 * extent(box,right);
		double height = .34 * extent(box,up);
		double edge = .5 * extent(box,dir) + 1;
		double ahead = ImpactLimits.sweepLength(speed);
		for (int i = 0; i < 5; i++) {
			Vec3 station = switch (i) {
				case 0 -> com;
				case 1, 2 -> middle.add(right.scale(i == 1 ? span : -span));
				case 3 -> middle.subtract(up.scale(height));
				default -> middle.add(up.scale(height));
			};
			Vec3 outer = station.add(dir.scale(edge + Math.abs(station.subtract(middle).dot(dir))));
			var own = WorldShipRayClip.clipShipBlock(level,id,outer,station.subtract(dir.scale(edge)));
			if (own == null) continue;
			Vec3 point = own.getLocation();
			Vec3 from = point.subtract(dir.scale(.5)), to = point.add(dir.scale(ahead));
			var hit = hardFace(level,id,from,to,WorldShipRayClip.clipWorldBlock(level,from,to));
			if (hit == null || hit.water()) continue;
			if (-incoming.sub(hit.velocity()).dot(hit.normal()) <= threshold) continue;
			if (dir.y < 0 && waterFirst(level, from, hit.point())) continue;
			return hit;
		}
		return null;
	}

	private static double extent(AABB box, Vec3 axis) {
		return Math.abs(axis.x)*box.getXsize()+Math.abs(axis.y)*box.getYsize()+Math.abs(axis.z)*box.getZsize();
	}

	private static boolean waterFirst(ServerLevel level, Vec3 from, Vec3 to) {
		if (wet(level,from)) return true;
		var fluid = WorldShipRayClip.clipFluid(level,from,to);
		if (fluid == null || fluid.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return false;
		var state = LoadedBlocks.state(level,fluid.getBlockPos());
		return state != null && state.getFluidState().is(FluidTags.WATER);
	}

	private static BlockHitResult entry(ServerLevel level, long id, Vec3 from, Vec3 to, BlockHitResult hit) {
		if (hit == null || !hit.isInside()) return hit;
		Vec3 retreat = from.subtract(to.subtract(from).normalize().scale(2));
		var retry = id == 0 ? WorldShipRayClip.clipWorldBlock(level,retreat,to)
				: WorldShipRayClip.clipShipBlock(level,id,retreat,to);
		return retry == null ? hit : retry;
	}

	private static LandingSurface hardFace(ServerLevel level, long id, Vec3 from, Vec3 to, BlockHitResult terrain) {
		var ground = entry(level,0,from,to,terrain);
		LandingSurface best = ground == null ? null : new LandingSurface(ground.getLocation(),
				wheel(Vec3.atLowerCornerOf(ground.getDirection().getNormal())), WheelVec.ZERO,
				wet(level,ground.getLocation()), 0);
		double nearest = best == null ? Double.POSITIVE_INFINITY : from.distanceToSqr(best.point());
		// Filter every candidate before voxel tracing. A nearer control surface must not mask another ship.
		for (Object ship : VsPhysics.rayShips(level,from,to,.05)) {
			long other = VsPhysics.shipId(ship);
			if (other <= 0 || other == id || VsPhysics.loadedShipById(level,other) == null) continue;
			var bounds = VsPhysics.worldBounds(ship);
			if (bounds == null || !bounds.contains(from) && bounds.clip(from,to).isEmpty()) continue;
			if (OwnAirframe.isOwn(level,id,other)) continue;
			var face = entry(level,other,from,to,WorldShipRayClip.clipShipBlock(level,other,from,to));
			if (face == null || from.distanceToSqr(face.getLocation()) >= nearest) continue;
			Vec3 n = VsPhysics.directionToWorld(ship, Vec3.atLowerCornerOf(face.getDirection().getNormal()), false);
			Vec3 v = VsPhysics.pointVelocity(ship, face.getLocation());
			if (n == null || v == null || !(n.lengthSqr() > 1e-8) || !Double.isFinite(v.lengthSqr())) continue;
			nearest = from.distanceToSqr(face.getLocation());
			best = new LandingSurface(face.getLocation(), wheel(n.normalize()), wheel(v), false, other);
		}
		return best;
	}
}
