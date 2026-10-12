package com.yourname.radaraddon.bread.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Bread 四型 / 二型左右 ATGM：弹药 {@code antitankmissile_1}/{@code _2}，激光制导。
 */
public class AtgmVehicleLauncherBlock extends AGMmissilemixedRACKBlock {
	public static final int HULL_SIXING = 0;
	public static final int HULL_LEFT = 1;
	public static final int HULL_RIGHT = 2;

	private final String tooltipId;
	private final int hull;
	private final int ammoCap;

	public AtgmVehicleLauncherBlock(String tooltipId, int hull, int ammoCap) {
		super(metalProps());
		this.tooltipId = tooltipId;
		this.hull = hull;
		this.ammoCap = Math.max(1, ammoCap);
	}

	@Override
	public int ammoCap() {
		return ammoCap;
	}

	@Override
	public void appendHoverText(ItemStack itemstack, BlockGetter level, List<Component> list, TooltipFlag flag) {
		list.add(Component.translatable("block.radaraddon." + tooltipId + ".description_0"));
		list.add(Component.translatable("block.radaraddon." + tooltipId + ".description_1"));
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		Direction facing = state.getValue(FACING);
		if (hull == HULL_LEFT) {
			return switch (facing) {
				default -> box(0, 0, 0, 13, 16, 16);
				case NORTH -> box(3, 0, 0, 16, 16, 16);
				case EAST -> box(0, 0, 3, 16, 16, 16);
				case WEST -> box(0, 0, 0, 16, 16, 13);
			};
		}
		if (hull == HULL_RIGHT) {
			return switch (facing) {
				default -> box(3, 0, 0, 16, 16, 16);
				case NORTH -> box(0, 0, 0, 13, 16, 16);
				case EAST -> box(0, 0, 0, 16, 16, 13);
				case WEST -> box(0, 0, 3, 16, 16, 16);
			};
		}
		return switch (facing) {
			default -> box(0, 5, -1, 16, 16, 16);
			case NORTH -> box(0, 5, 0, 16, 16, 17);
			case EAST -> box(-1, 5, 0, 16, 16, 16);
			case WEST -> box(0, 5, 0, 17, 16, 16);
		};
	}

	@Override
	public VoxelShape getVisualShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return getShape(state, world, pos, context);
	}
}
