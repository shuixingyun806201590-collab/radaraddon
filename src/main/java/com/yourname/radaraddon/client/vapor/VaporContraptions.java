package com.yourname.radaraddon.client.vapor;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;

/**
 * VAPOR-1b: wings inside Create contraptions riding a VS ship (ControlCraft's compact flap / wing controller are such
 * contraptions; this class only uses Create's own API, never ControlCraft's). Only touched after {@link VaporFrames#createLoaded()}.
 * The contraption's blocks are read from its block map (no level reads); shapes from {@code getShape} with an empty getter, a
 * throwing shape counts as a full block when it blocks motion. Client thread only.
 */
final class VaporContraptions {
	static final int MAX_BLOCKS = 4096;
	private static boolean shapeFailureLogged;

	private VaporContraptions() {}

	/** Contraption entities whose position lies in this ship's shipyard bounds (VS keeps them in shipyard coordinates). */
	static void collect(ClientLevel level, WingScanEntry shipScan, List<Entity> out) {
		if (!shipScan.boundsKnown) return;
		collect(level, new AABB(shipScan.minX - 2, shipScan.minY - 2, shipScan.minZ - 2,
				shipScan.minX + shipScan.sx + 2, shipScan.minY + shipScan.sy + 2, shipScan.minZ + shipScan.sz + 2), out);
	}

	/** Contraption entities in {@code box} (also used with the ship's world bounds, for contraptions kept in world coordinates). */
	static void collect(ClientLevel level, AABB box, List<Entity> out) {
		out.addAll(level.getEntitiesOfClass(AbstractContraptionEntity.class, box, e -> e.isAlive() && e.getContraption() != null));
	}

	/** Fills and extracts the contraption's grid when it is new, its block bounds changed, or its periodic re-scan is due. */
	static void track(Entity entity, WingScanEntry e, long now) {
		e.seenTick = now;
		if (!(entity instanceof AbstractContraptionEntity ce)) return;
		Contraption c = ce.getContraption();
		if (c == null) return;
		Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = c.getBlocks();
		int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
		for (BlockPos p : blocks.keySet()) {
			x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
			x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
		}
		if (blocks.isEmpty()) return;
		int sx = x1 - x0 + 1, sy = y1 - y0 + 1, sz = z1 - z0 + 1;
		boolean moved = !e.boundsKnown || x0 != e.minX || y0 != e.minY || z0 != e.minZ || sx != e.sx || sy != e.sy || sz != e.sz;
		if (!moved && e.geometry != null && now - e.doneTick < WingScan.RESCAN_TICKS) return;
		e.boundsKnown = true;
		e.minX = x0; e.minY = y0; e.minZ = z0; e.sx = sx; e.sy = sy; e.sz = sz;
		e.tooBig = blocks.size() > MAX_BLOCKS || sx > WingScan.MAX_SIDE || sy > WingScan.MAX_SIDE || sz > WingScan.MAX_SIDE;
		if (e.tooBig) {
			e.geometry = WingGeometry.NONE;
			e.doneTick = now;
			return;
		}
		long t0 = System.nanoTime();
		WingScan.start(e);
		for (StructureTemplate.StructureBlockInfo info : blocks.values()) {
			BlockState state = info.state();
			if (state.isAir()) continue;
			BlockPos p = info.pos();
			int lx = p.getX() - x0, ly = p.getY() - y0, lz = p.getZ() - z0;
			VoxelShape shape;
			try {
				shape = state.getShape(EmptyBlockGetter.INSTANCE, p);
			} catch (RuntimeException ex) {
				if (!shapeFailureLogged) {
					shapeFailureLogged = true;
					WingScan.LOG.warn("[VAPOR] contraption getShape failed for {}, using blocksMotion()", state, ex);
				}
				if (state.blocksMotion()) { e.grid.addFull(lx, ly, lz); e.blocks++; }
				continue;
			}
			if (shape.isEmpty()) continue;
			for (AABB a : shape.toAabbs()) e.grid.addBox(lx, ly, lz, a.minX, a.minY, a.minZ, a.maxX, a.maxY, a.maxZ);
			e.blocks++;
		}
		long spent = System.nanoTime() - t0;
		e.scanNanos = spent;
		e.maxTickNanos = spent;
		e.scanTicks = 1;
		WingScan.finish(e, now);
	}

	/**
	 * Frame of the contraption's local block space (origin at its block-minimum corner): Create's local → its level, then the
	 * carrying ship's shipyard → world ({@code render}: VS render transform).
	 */
	static boolean frame(Entity entity, Object ship, WingScanEntry s, float partial, boolean render, double[] out) {
		if (!(entity instanceof AbstractContraptionEntity ce) || !s.boundsKnown) return false;
		Vec3 o = world(ce, ship, s.minX, s.minY, s.minZ, partial, render);
		Vec3 x = world(ce, ship, s.minX + 1, s.minY, s.minZ, partial, render);
		Vec3 y = world(ce, ship, s.minX, s.minY + 1, s.minZ, partial, render);
		Vec3 z = world(ce, ship, s.minX, s.minY, s.minZ + 1, partial, render);
		if (o == null || x == null || y == null || z == null) return false;
		VaporFrames.set(out, o, x, y, z);
		return true;
	}

	private static Vec3 world(AbstractContraptionEntity ce, Object ship, double x, double y, double z, float partial, boolean render) {
		Vec3 inLevel = ce.toGlobalVector(new Vec3(x, y, z), partial);
		return ship == null ? inLevel : VsPhysics.pointToWorld(ship, inLevel, render);
	}
}
