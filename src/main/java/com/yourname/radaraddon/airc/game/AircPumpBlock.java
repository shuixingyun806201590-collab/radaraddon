package com.yourname.radaraddon.airc.game;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;

/**
 * AIRC: the bilge pump. A full block of a ship's hull; while it has a redstone signal it takes the water out of the chambers
 * that touch its six faces and puts it overboard (the water is simply gone from the ship), so much a second (the config's
 * pumpRate), shared between those chambers. It needs no block entity: it ticks itself while powered. Turning it on or off
 * changes only its state, not whether it holds water, so the hull is not read again.
 */
public final class AircPumpBlock extends Block {
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	private static final int EVERY = 2;

	public AircPumpBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5f, 6.0f).requiresCorrectToolForDrops().sound(SoundType.METAL));
		registerDefaultState(stateDefinition.any().setValue(POWERED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(POWERED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(POWERED, ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));
	}

	@Override
	public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
		if (!level.isClientSide && state.getValue(POWERED)) level.scheduleTick(pos, this, EVERY);
	}

	@Override
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block from, BlockPos fromPos, boolean moving) {
		if (level.isClientSide) return;
		boolean on = level.hasNeighborSignal(pos);
		if (on == state.getValue(POWERED)) return;
		level.setBlock(pos, state.setValue(POWERED, on), 3);
		if (on) level.scheduleTick(pos, this, EVERY);
	}

	@Override
	public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (!state.getValue(POWERED)) return;
		level.scheduleTick(pos, this, EVERY);
		AircWorld world = AircWorld.peek(level);
		if (world == null || !AircConfig.enabled()) return;
		double took = world.pump(pos, AircConfig.pumpRate() * EVERY * 0.05);
		if (!(took > 0)) return;
		// it is heard and seen working only while it really moves water
		if (level.getGameTime() % 16 < EVERY) level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.5f, 0.7f + random.nextFloat() * 0.2f);
		if (random.nextInt(3) == 0) level.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 3, 0.2, 0.0, 0.2, 0.02);
	}

	@Override
	public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> lines, TooltipFlag flag) {
		lines.add(Component.translatable("block.radaraddon.airc_pump.tip").withStyle(ChatFormatting.GRAY));
	}
}
