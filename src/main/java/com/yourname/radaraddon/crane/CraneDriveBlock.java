package com.yourname.radaraddon.crane;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Turret drive (传动控制座, KD-1, user 11-03: control the turret tree with Create rotation instead of a GUI). Create's
 * transmission does not run inside a moving structure, so the levels riding a turret (luff hinges, booms, hooks, upper
 * turrets) cannot take a shaft themselves; this block stays on the ground next to the turret and drives one
 * {@link CraneDriveChannel} of it: shaft speed = how fast, direction = which way, stopped = hold. One block per
 * channel (a Create block has one speed); the wrench switches the channel. It links to an ordinance_tel touching it, or
 * through other drive blocks touching each other. Shaft along AXIS, both ends. Must stay a top-level class.
 */
public class CraneDriveBlock extends RotatedPillarKineticBlock implements IBE<CraneDriveBlockEntity> {

	public static final EnumProperty<CraneDriveChannel> CHANNEL = EnumProperty.create("channel", CraneDriveChannel.class);

	public CraneDriveBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(2.5F, 8.0F)
				.sound(SoundType.METAL)
				.noOcclusion());
		registerDefaultState(defaultBlockState().setValue(CHANNEL, CraneDriveChannel.LUFF));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(CHANNEL);
	}

	public static boolean isDrive(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof CraneDriveBlock;
	}

	/**
	 * Shaft along AXIS, both ends - but never into a turret or a crane base: the drive only commands it (user 11-03: under
	 * the turret it fed the turret's own shaft input, so whatever the channel the whole turret just spun; RIG-3 review 1:
	 * the same behind a crane base's back shaft).
	 */
	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		if (face.getAxis() != state.getValue(AXIS)) {
			return false;
		}
		net.minecraft.world.level.block.Block next = world.getBlockState(pos.relative(face)).getBlock();
		return !(next instanceof com.yourname.radaraddon.ordnance.OrdinanceTelBlock)
				&& !(next instanceof com.yourname.radaraddon.crane.rig.CraneBaseBlock)
				&& !(next instanceof com.yourname.radaraddon.crane.rig.CraneGantryBaseBlock); // GAN-2: nor into a gantry base
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return state.getValue(AXIS);
	}

	/** Wrench: next channel (sneak-wrench still picks it up, Create's default). The shaft axis stays. */
	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		Level level = context.getLevel();
		CraneDriveChannel next = state.getValue(CHANNEL).next();
		if (!level.isClientSide()) {
			level.setBlock(context.getClickedPos(), state.setValue(CHANNEL, next), 3);
			if (context.getPlayer() != null) {
				context.getPlayer().displayClientMessage(Component.translatable("message.radaraddon.crane_drive.channel",
						Component.translatable("radaraddon.crane_drive.channel." + next.getSerializedName())), true);
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public Class<CraneDriveBlockEntity> getBlockEntityClass() {
		return CraneDriveBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends CraneDriveBlockEntity> getBlockEntityType() {
		return RadarAddonMod.CRANE_DRIVE_BE.get();
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new CraneDriveBlockEntity(pos, state);
	}

	@Nullable
	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide || type != RadarAddonMod.CRANE_DRIVE_BE.get()) {
			return null;
		}
		return (BlockEntityTicker<T>) (BlockEntityTicker<CraneDriveBlockEntity>) (lvl, pos, st, be) -> be.tick();
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_drive.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
