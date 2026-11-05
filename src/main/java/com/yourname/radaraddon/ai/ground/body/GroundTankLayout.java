package com.yourname.radaraddon.ai.ground.body;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * GV-9: lays a ground blueprint out in the world as plain blocks (no VS ship), with its BE data (the CBC gun's Connections) and its super
 * glue boxes as world {@link SuperGlueEntity}s, nose south. This is the TAOV route the user asked for (10-30): the player checks the layout
 * (CBC mount on the hull layer, cannon two blocks above it, {@code cannon_companion} beside the mount with the turret armour glued to it,
 * the gun glued on its own) and saves it with the {@code taov_core:ai_schematic} block; that schematic is then bundled and spawned by
 * TAOV. Same cell rules as {@link GroundTankBuild#place}: air / replaceable cells only. Overworld only. Top-level class.
 */
public final class GroundTankLayout {
	private GroundTankLayout() {
	}

	/** Places {@code bp} with its turret ring over {@code ground}; returns null on success, else why nothing was placed. */
	public static String place(ServerLevel level, GroundBlueprint bp, Vec3 ground) {
		if (level.dimension() != Level.OVERWORLD) {
			return "只在主世界";
		}
		BlockPos o = GroundTankBuild.origin(bp, ground);
		for (BlockPos rel : bp.positions) {
			BlockPos p = o.offset(rel);
			if (!level.isLoaded(p)) {
				return "区块未加载 " + p.toShortString();
			}
			BlockState there = level.getBlockState(p);
			if (!there.isAir() && !there.canBeReplaced()) {
				return "被 " + there.getBlock().getName().getString() + " 挡住 " + p.toShortString();
			}
		}
		for (int i = 0; i < bp.positions.size(); i++) {
			level.setBlock(o.offset(bp.positions.get(i)), bp.states.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		for (int i = 0; i < bp.positions.size(); i++) {
			CompoundTag data = bp.data.get(i);
			if (data == null) {
				continue;
			}
			BlockPos p = o.offset(bp.positions.get(i));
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
		for (int[] b : bp.glue) {
			BlockPos lo = o.offset(b[0], b[1], b[2]);
			BlockPos hi = o.offset(b[3], b[4], b[5]);
			AABB box = new AABB(Math.min(lo.getX(), hi.getX()), Math.min(lo.getY(), hi.getY()), Math.min(lo.getZ(), hi.getZ()),
					Math.max(lo.getX(), hi.getX()) + 1, Math.max(lo.getY(), hi.getY()) + 1, Math.max(lo.getZ(), hi.getZ()) + 1);
			level.addFreshEntity(new SuperGlueEntity(level, box));
		}
		return null;
	}
}
