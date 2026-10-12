package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.cannon.AntiairLauncherMountFire;
import com.yourname.radaraddon.bread.cannon.AntiairLauncherTriad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

/**
 * Static/world redstone fire for AA launchers (center / mixed / antitank skins).
 */
public class AntiairmissilelaunchergoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		if (!(world instanceof ServerLevel level)) {
			return;
		}
		BlockPos pos = BlockPos.containing(x, y, z);
		BlockEntity be = level.getBlockEntity(pos);
		if (be == null) {
			return;
		}
		Direction facing = facingOf(level.getBlockState(pos));
		Vec3 look = new Vec3(facing.getStepX(), facing.getStepY() + 0.05, facing.getStepZ());
		Vec3 from = new Vec3(x + 0.5, y + 0.5, z + 0.5).add(look.normalize().scale(AntiairLauncherTriad.MUZZLE_ALONG));
		AntiairLauncherMountFire.tryFire(level, be, from, look);
	}

	private static Direction facingOf(BlockState bs) {
		Property<?> prop = bs.getBlock().getStateDefinition().getProperty("facing");
		if (prop instanceof DirectionProperty dp) {
			return bs.getValue(dp);
		}
		prop = bs.getBlock().getStateDefinition().getProperty("axis");
		if (prop instanceof EnumProperty<?> ep && ep.getPossibleValues().toArray()[0] instanceof Direction.Axis) {
			@SuppressWarnings("unchecked")
			EnumProperty<Direction.Axis> axisProp = (EnumProperty<Direction.Axis>) ep;
			return Direction.fromAxisAndDirection(bs.getValue(axisProp), Direction.AxisDirection.POSITIVE);
		}
		return Direction.NORTH;
	}
}
