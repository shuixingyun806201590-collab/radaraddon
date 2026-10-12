package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherleftBlock;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherrightBlock;
import com.yourname.radaraddon.bread.block.entity.AntiairmissilelauncherblockBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AntiairmissilelauncherleftBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AntiairmissilelauncherrightBlockEntity;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeInteract;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * L-C-R triad collect / CBC-mounted fire for AA launchers.
 */
public final class AntiairLauncherTriad {
	/** Local muzzle offset along FACING (block centers → tip), matches static launcher fire. */
	public static final double MUZZLE_ALONG = 2.6;

	private AntiairLauncherTriad() {}

	public record Capture(Direction facing, List<BlockPos> worldPositions) {}

	@Nullable
	public static Capture find(Level level, BlockPos centerPos) {
		BlockState startState = level.getBlockState(centerPos);
		if (!(startState.getBlock() instanceof MountableAaLauncher launcher)) {
			return null;
		}
		Direction facing = launcher.getFacing(startState);
		List<BlockPos> worldPositions = new ArrayList<>(3);
		worldPositions.add(centerPos);
		if (launcher.collectWings()) {
			tryAddWing(level, centerPos.relative(facing.getCounterClockWise()), facing, true, worldPositions);
			tryAddWing(level, centerPos.relative(facing.getClockWise()), facing, false, worldPositions);
		}
		return new Capture(facing, worldPositions);
	}

	public static boolean fillBlocks(Contraption contraption, Level level, BlockPos centerPos,
			BiFunction<Level, BlockPos, CompoundTag> nbtGetter) {
		Capture capture = find(level, centerPos);
		if (capture == null) {
			return false;
		}
		contraption.getBlocks().clear();
		contraption.presentBlockEntities.clear();
		for (BlockPos worldPos : capture.worldPositions()) {
			BlockState state = level.getBlockState(worldPos);
			CompoundTag nbt = nbtGetter.apply(level, worldPos);
			BlockPos localPos = worldPos.subtract(centerPos);
			StructureBlockInfo info = new StructureBlockInfo(localPos, state, nbt);
			contraption.getBlocks().put(localPos, info);
			if (nbt != null) {
				BlockEntity be = BlockEntity.loadStatic(localPos, state, nbt);
				if (be != null) {
					be.setLevel(level);
					contraption.presentBlockEntities.put(localPos, be);
				}
			}
		}
		return !contraption.getBlocks().isEmpty();
	}

	private static void tryAddWing(Level level, BlockPos wingPos, Direction facing, boolean leftWing,
			List<BlockPos> out) {
		BlockState state = level.getBlockState(wingPos);
		Block block = state.getBlock();
		boolean match = leftWing
				? block instanceof AntiairmissilelauncherleftBlock
				: block instanceof AntiairmissilelauncherrightBlock;
		if (!match) {
			return;
		}
		Direction wingFacing = state.hasProperty(AntiairmissilelauncherleftBlock.FACING)
				? state.getValue(AntiairmissilelauncherleftBlock.FACING)
				: facing;
		if (wingFacing != facing) {
			return;
		}
		out.add(wingPos);
	}

	public static AABB boundsOf(Contraption contraption) {
		AABB bb = new AABB(BlockPos.ZERO);
		for (BlockPos p : contraption.getBlocks().keySet()) {
			bb = bb.minmax(new AABB(p));
		}
		return bb;
	}

	public static boolean isLauncherBe(BlockEntity be) {
		return be instanceof AntiairmissilelauncherblockBlockEntity
				|| be instanceof AntiairmissilelauncherleftBlockEntity
				|| be instanceof AntiairmissilelauncherrightBlockEntity
				|| be instanceof com.yourname.radaraddon.bread.block.entity.MountableAaLauncherBlockEntity;
	}

	/**
	 * Fire like CBC: derive world look from {@code toGlobalVector} of local tip vs base
	 * (includes pitch/yaw), then {@link CannonScopeAttachments#ensureWorldCoords} for VS ships.
	 */
	public static void fireAllMounted(ServerLevel level, PitchOrientedContraptionEntity poce,
			Map<BlockPos, BlockEntity> presentBlockEntities, Direction initialFacing) {
		if (level == null || poce == null || initialFacing == null) {
			return;
		}
		BlockPos mountHint = CannonScopeInteract.mountFromPoce(poce);
		Vec3 localAlong = new Vec3(initialFacing.getStepX(), initialFacing.getStepY(), initialFacing.getStepZ())
				.scale(MUZZLE_ALONG);

		for (Map.Entry<BlockPos, BlockEntity> entry : presentBlockEntities.entrySet()) {
			if (!isLauncherBe(entry.getValue())) {
				continue;
			}
			BlockPos local = entry.getKey();
			Vec3 localBase = Vec3.atCenterOf(local);
			Vec3 localTip = localBase.add(localAlong);

			Vec3 base = CannonScopeAttachments.ensureWorldCoords(level, mountHint, poce.toGlobalVector(localBase, 0.0F));
			Vec3 tip = CannonScopeAttachments.ensureWorldCoords(level, mountHint, poce.toGlobalVector(localTip, 0.0F));
			Vec3 look = tip.subtract(base);
			if (look.lengthSqr() < 1.0E-8) {
				continue;
			}
			look = look.normalize();
			if (!com.yourname.radaraddon.munition.MunitionLoad.aaReadyToFire(entry.getValue())) {
				continue;
			}
			if (AntiairLauncherMountFire.tryFire(level, entry.getValue(), tip, look, mountHint)) {
				BlockEntity fired = entry.getValue();
				CompoundTag nbt = fired.saveWithFullMetadata();
				BlockState st = fired.getBlockState();
				poce.setBlock(local, new StructureBlockInfo(local, st, nbt));
				return;
			}
		}
	}
}
