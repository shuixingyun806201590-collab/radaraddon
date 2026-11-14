package com.yourname.radaraddon.parachute;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * PC-5 fighter drag chute housing, set in a VS aircraft's tail, its door ({@link #FACING}) facing aft - the way the chute
 * goes out: {@code drag_chute} (减速伞舱) one ribbon canopy on a riser, as the J-10 / F-16 / Typhoon; {@code twin_drag_chute}
 * (双减速伞舱) a pair of cruciform canopies, as the Su-27 / Su-30 / J-11 ({@link #twin}). Right click arms / disarms it:
 * armed, it deploys itself once the main gear is down and rolling fast (DragChuteBlockEntity, DragChuteMath.autoDeploy).
 * A redstone rising edge deploys it, or, out, jettisons it. Spent, a cargo chute (the pair: a heavy cargo chute) packs it
 * again, its dye the canopies' colour. Messages and tooltips under the block's own description id. The models:
 * tools/ai/gen_drag_chute_art.py. Top-level class.
 */
public class DragChuteBlock extends BaseEntityBlock {

	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final BooleanProperty PACKED = BooleanProperty.create("packed");
	public static final BooleanProperty ARMED = BooleanProperty.create("armed");
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	private static final VoxelShape SHAPE = box(2, 2, 2, 14, 14, 14), TWIN_SHAPE = box(1, 3, 1, 15, 13, 15);
	private final boolean twin;

	public DragChuteBlock(boolean twin) {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
		this.twin = twin;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(PACKED, true).setValue(ARMED, false).setValue(POWERED, false));
	}

	/** A pair of cruciform canopies (the Su-27's), not one ribbon canopy (the J-10's). */
	public boolean twin() {
		return twin;
	}

	/** What packs it again: a cargo chute; the pair, a heavy cargo chute. */
	boolean repacksWith(ItemStack held) {
		return held.is(twin ? ParachuteRegistry.HEAVY_CARGO_CHUTE.get() : ParachuteRegistry.CARGO_CHUTE.get());
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(FACING, PACKED, ARMED, POWERED);
	}

	/** Placed looking aft along the fuselage: the door faces the way the player looks. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection()).setValue(POWERED, ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return twin ? TWIN_SHAPE : SHAPE;
	}

	/** Packed: arm / disarm. Spent: a cargo chute packs it again. Otherwise its state in the action bar. */
	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!(level.getBlockEntity(pos) instanceof DragChuteBlockEntity be)) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getItemInHand(hand);
		if (!state.getValue(PACKED) && !be.deployed() && repacksWith(held)) {
			if (!level.isClientSide()) {
				be.repack(held);
				if (!player.getAbilities().instabuild) {
					held.shrink(1);
				}
				level.setBlock(pos, state.setValue(PACKED, true), Block.UPDATE_ALL);
				level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.BLOCKS, 1.0F, 0.9F);
			}
			return InteractionResult.sidedSuccess(level.isClientSide());
		}
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide()) {
			String key;
			if (state.getValue(PACKED)) {
				boolean armed = !state.getValue(ARMED);
				level.setBlock(pos, state.setValue(ARMED, armed), Block.UPDATE_ALL);
				level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F, armed ? 0.9F : 0.6F);
				key = armed ? be.onShip() ? "armed" : "armed_no_ship" : "disarmed";
			} else {
				key = be.deployed() ? "deployed" : "spent";
			}
			player.displayClientMessage(Component.translatable(getDescriptionId() + ".state." + key), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}

	/** A redstone rising edge: deploy (packed), or jettison (out). */
	@Override
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block from, BlockPos fromPos, boolean moving) {
		if (level.isClientSide()) {
			return;
		}
		boolean powered = level.hasNeighborSignal(pos);
		if (powered != state.getValue(POWERED)) {
			level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
			if (powered && level.getBlockEntity(pos) instanceof DragChuteBlockEntity be) {
				be.pulse();
			}
		}
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new DragChuteBlockEntity(pos, state);
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, ParachuteRegistry.DRAG_CHUTE_BE.get(), DragChuteBlockEntity::tick);
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable(getDescriptionId() + ".tip").withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable(getDescriptionId() + ".tip2").withStyle(ChatFormatting.DARK_GRAY));
	}
}
