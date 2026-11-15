package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.crane.rig.CraneBaseFaces;
import com.yourname.radaraddon.crane.rig.CraneRigDrive;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

/**
 * CVBG-RAIL-1 §3.1 / §3.3: a slide rail that also drives - a shaft on its left, right or underside sets the carriage's
 * target speed (Create's piston rate, {@link CarriageDynamics#driveSpeed}); 0 RPM brakes. It counts as one node of the
 * line. Reads the touching shaft's speed like the crane base (CraneBaseFaces.rpm; no stress drawn, as the crane).
 * No block entity. Top-level class.
 */
public class SlideRailDriveBlock extends SlideRailBlock {

	public SlideRailDriveBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(3.5F, 10.0F).sound(SoundType.METAL).noOcclusion()
				.pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));
	}

	/**
	 * Shaft RPM driving this block at {@code pos} (a loaded chunk only; 0 if none): the two faces across the rail and
	 * the underside, the larger |RPM| winning (CraneRigDrive.pick). Positive drives toward +axis.
	 */
	public static float rpm(Level level, BlockPos pos, BlockState state) {
		Direction a = state.getValue(AXIS) == Direction.Axis.X ? Direction.NORTH : Direction.WEST;
		float r = 0.0F;
		for (Direction d : new Direction[] {a, a.getOpposite(), Direction.DOWN}) {
			// the neighbour's chunk must already be loaded (TK-016 4; gate-3 review low): never wait on it
			if (com.yourname.radaraddon.world.LoadedBlocks.state(level, pos.relative(d)) != null) {
				r = CraneRigDrive.pick(r, CraneBaseFaces.rpm(level, pos, d));
			}
		}
		return r;
	}

	/** Are all three shaft sides (left, right, underside) in loaded chunks? */
	public static boolean shaftSidesLoaded(Level level, BlockPos pos, BlockState state) {
		Direction a = state.getValue(AXIS) == Direction.Axis.X ? Direction.NORTH : Direction.WEST;
		for (Direction d : new Direction[] {a, a.getOpposite(), Direction.DOWN}) {
			if (com.yourname.radaraddon.world.LoadedBlocks.state(level, pos.relative(d)) == null) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Does a shaft touch it (left, right or underside)? A drive block without one is a plain rail: the carriage runs
	 * free (design check M4; "0 RPM brakes" needs a shaft standing still).
	 */
	public static boolean hasShaft(Level level, BlockPos pos, BlockState state) {
		Direction a = state.getValue(AXIS) == Direction.Axis.X ? Direction.NORTH : Direction.WEST;
		for (Direction d : new Direction[] {a, a.getOpposite(), Direction.DOWN}) {
			if (com.yourname.radaraddon.world.LoadedBlocks.state(level, pos.relative(d)) != null && CraneBaseFaces.shaftAt(level, pos, d) != null) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.slide_rail_drive.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
