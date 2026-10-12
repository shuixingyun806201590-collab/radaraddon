package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * MCreator {@code getDirection}。必须独立顶层类，禁止 Procedure 匿名 {@code $1}。
 */
public final class BlockFacing {
	private BlockFacing() {}

	public static Direction of(BlockState bs) {
		if (bs == null) return Direction.NORTH;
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
