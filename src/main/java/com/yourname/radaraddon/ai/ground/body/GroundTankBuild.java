package com.yourname.radaraddon.ai.ground.body;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.blueprint.BlueprintBlockNbt;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;

import java.util.ArrayList;
import java.util.List;

/**
 * GV-3 L9 → VS: one AI tank being built from a {@link GroundBlueprint}, a few server ticks long (PL-007: our own path, no
 * TAOV pool ship). Steps, one per tick:
 * <ol>
 * <li>place the blocks (with the CBC cannon BE data) in the world, nose south, onto air / replaceable cells only, then
 * {@code createShipWithBlocks};</li>
 * <li>turn the hull to the requested heading (VS teleport about its own centre; blocks stay unrotated in the shipyard,
 * so no block state or BE direction is rewritten);</li>
 * <li>super glue the turret boxes in the shipyard (VS keeps create:super_glue there);</li>
 * <li>assemble the {@code ordinance_tel}: TK-005 peels the CBC mount and assembles the gun as the nested elevation level.</li>
 * </ol>
 * Overworld only (DIM-1 rule for campaign units). Top-level class.
 */
public final class GroundTankBuild {
	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
	static final int ASSEMBLE_TRIES = 40;

	final ServerLevel level;
	final GroundBlueprint bp;
	/** Ground point under the turret ring, and the nose heading (MC yaw, deg). */
	final Vec3 ground;
	final double headingDeg;
	int step;
	int tries;
	@Nullable
	Object ship;
	long shipId;
	BlockPos center;
	BlockPos telYard;
	final List<BlockPos> placed = new ArrayList<>();
	String result = "";
	boolean done;
	boolean ok;

	GroundTankBuild(ServerLevel level, GroundBlueprint bp, Vec3 ground, double headingDeg) {
		this.level = level;
		this.bp = bp;
		this.ground = ground;
		this.headingDeg = headingDeg;
	}

	/** Blueprint origin so that the turret column stands on {@code ground}, hull one block up (tracks drop 0.5 m). */
	BlockPos origin() {
		return origin(bp, ground);
	}

	static BlockPos origin(GroundBlueprint bp, Vec3 ground) {
		return BlockPos.containing(ground.x - bp.tel.getX(), Math.floor(ground.y) + 1 - bp.tel.getY(), ground.z - bp.tel.getZ());
	}

	void tick() {
		if (done) {
			return;
		}
		try {
			if (step == 0) {
				place();
			} else if (step == 1) {
				turn();
			} else if (step == 2) {
				glue();
			} else {
				assemble();
			}
		} catch (RuntimeException e) {
			finish(false, "exception " + e);
			LOG.warn("[GV-3] tank build failed at step {}", step, e);
		}
	}

	private void place() {
		if (level.dimension() != Level.OVERWORLD) {
			finish(false, "not the overworld");
			return;
		}
		BlockPos o = origin();
		for (BlockPos rel : bp.positions) {
			BlockPos p = o.offset(rel);
			if (!level.isLoaded(p)) {
				finish(false, "area not loaded at " + p.toShortString());
				return;
			}
			BlockState there = level.getBlockState(p);
			if (!there.isAir() && !there.canBeReplaced()) {
				finish(false, "blocked by " + there.getBlock() + " at " + p.toShortString());
				return;
			}
		}
		for (int i = 0; i < bp.positions.size(); i++) {
			BlockPos p = o.offset(bp.positions.get(i));
			level.setBlock(p, bp.states.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			placed.add(p);
		}
		for (int i = 0; i < bp.positions.size(); i++) {
			CompoundTag data = bp.data.get(i);
			if (data == null) {
				continue;
			}
			BlockPos p = placed.get(i);
			BlockEntity be = level.getBlockEntity(p);
			if (be != null) {
				CompoundTag tag = be.saveWithFullMetadata();
				tag.merge(data);
				tag.putInt("x", p.getX());
				tag.putInt("y", p.getY());
				tag.putInt("z", p.getZ());
				be.load(tag);
				be.setChanged();
			}
		}
		center = o.offset(bp.tel);
		ship = VS2ShipOps.createShipWithBlocks(level, center, placed);
		if (ship == null) {
			for (BlockPos p : placed) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			finish(false, "createShipWithBlocks failed");
			return;
		}
		shipId = VsPhysics.shipId(ship);
		telYard = BlueprintBlockNbt.toShipyardPos(ship, center, center);
		VS2ShipOps.renameShip(ship, "ai_ground_" + bp.name + "_" + shipId);
		step = 1;
	}

	private void turn() {
		double yaw = Math.toRadians(headingDeg);
		if (Math.abs(Math.sin(yaw)) > 1.0e-6 || Math.cos(yaw) < 0) {
			Vec3 at = VsPhysics.worldPos(ship);
			// local +z (nose) -> world (-sin ψ, 0, cos ψ): a rotation of -ψ about +y
			Quaterniond q = new Quaterniond().rotateY(-yaw);
			if (at != null) {
				VsPhysics.teleportPose(level, ship, at, q);
			}
		}
		step = 2;
	}

	private void glue() {
		ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		if (yard == null) {
			yard = level;
		}
		BlockPos o = origin();
		for (int[] b : bp.glue) {
			BlockPos lo = BlueprintBlockNbt.toShipyardPos(ship, center, o.offset(b[0], b[1], b[2]));
			BlockPos hi = BlueprintBlockNbt.toShipyardPos(ship, center, o.offset(b[3], b[4], b[5]));
			AABB box = new AABB(Math.min(lo.getX(), hi.getX()), Math.min(lo.getY(), hi.getY()), Math.min(lo.getZ(), hi.getZ()),
					Math.max(lo.getX(), hi.getX()) + 1, Math.max(lo.getY(), hi.getY()) + 1, Math.max(lo.getZ(), hi.getZ()) + 1);
			yard.addFreshEntity(new SuperGlueEntity(yard, box));
		}
		step = 3;
	}

	private void assemble() {
		ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		if (yard == null) {
			yard = level;
		}
		BlockEntity be = ExistingBlockEntities.get(yard, telYard);
		if (be instanceof OrdinanceTelBlockEntity tel) {
			if (!tel.taov$isAssembled()) {
				tel.assemble();
			}
			if (tel.taov$isAssembled()) {
				finish(true, "ship " + shipId + " turret assembled");
				return;
			}
		}
		if (++tries >= ASSEMBLE_TRIES) {
			finish(false, "turret did not assemble (TEL " + (be == null ? "not loaded" : be.getClass().getSimpleName()) + ")");
		}
	}

	private void finish(boolean success, String why) {
		done = true;
		ok = success;
		result = why;
		LOG.info("[GV-3] tank {} build {}: {}", bp.name, success ? "done" : "failed", why);
	}
}
