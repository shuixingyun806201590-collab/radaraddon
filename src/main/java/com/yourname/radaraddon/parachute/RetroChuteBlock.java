package com.yourname.radaraddon.parachute;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * PC-4 rocket retro-thrust parachute pack (火箭反推伞包), set on the deck of a VS tank (any ship). Packed, it watches its
 * ship's fall (RetroChuteBlockEntity): falling faster than RetroMath.FALL_TRIGGER with RetroMath.MIN_HEIGHT of air below,
 * or on a redstone rising edge, the canopies come out (RetroCanopyEntity) and the block shows the empty tray. Spent, it
 * is packed again with a heavy cargo chute (right click). Right click otherwise says what it is doing. The block model:
 * tools/ai/gen_retro_chute_art.py. Top-level class.
 */
public class RetroChuteBlock extends BaseEntityBlock {

	public static final BooleanProperty PACKED = BooleanProperty.create("packed");
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	/** The tray; packed, the canvas bundle and the rocket pack on it. */
	private static final VoxelShape TRAY = box(1, 0, 1, 15, 3, 15);
	private static final VoxelShape FULL = Shapes.or(TRAY, box(2, 3, 2, 14, 11, 14), box(5, 11, 5, 11, 14.5, 11));

	public RetroChuteBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.5F, 6.0F).sound(SoundType.WOOL).noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(PACKED, true).setValue(POWERED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(PACKED, POWERED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(POWERED, ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return state.getValue(PACKED) ? FULL : TRAY;
	}

	/** Spent: a heavy cargo chute packs it again (its colour, when dyed); otherwise the pack's state in the action bar. */
	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		ItemStack held = player.getItemInHand(hand);
		if (!(level.getBlockEntity(pos) instanceof RetroChuteBlockEntity be)) {
			return InteractionResult.PASS;
		}
		if (!state.getValue(PACKED) && !be.deployed() && held.is(ParachuteRegistry.HEAVY_CARGO_CHUTE.get())) {
			if (!level.isClientSide()) {
				be.repack(held);
				if (!player.getAbilities().instabuild) {
					held.shrink(1);
				}
				level.setBlock(pos, state.setValue(PACKED, true), Block.UPDATE_ALL);
				level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.BLOCKS, 1.0F, 0.8F);
			}
			return InteractionResult.sidedSuccess(level.isClientSide());
		}
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide()) {
			String key = state.getValue(PACKED) ? be.onShip() ? "armed" : "no_ship" : be.deployed() ? "deployed" : "spent";
			player.displayClientMessage(Component.translatable("block.radaraddon.retro_chute.state." + key), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}

	/** A redstone rising edge pulls the canopies (packed, on a ship). */
	@Override
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block from, BlockPos fromPos, boolean moving) {
		if (level.isClientSide()) {
			return;
		}
		boolean powered = level.hasNeighborSignal(pos);
		if (powered != state.getValue(POWERED)) {
			level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
			if (powered && state.getValue(PACKED) && level.getBlockEntity(pos) instanceof RetroChuteBlockEntity be) {
				be.pulse();
			}
		}
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new RetroChuteBlockEntity(pos, state);
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, ParachuteRegistry.RETRO_CHUTE_BE.get(), RetroChuteBlockEntity::tick);
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable("block.radaraddon.retro_chute.tip").withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable("block.radaraddon.retro_chute.tip2").withStyle(ChatFormatting.DARK_GRAY));
	}
}
