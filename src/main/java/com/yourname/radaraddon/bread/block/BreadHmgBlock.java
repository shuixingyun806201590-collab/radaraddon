package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.world.inventory.HeavymachinegunguiMenu;
import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import java.util.List;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

/** A firing heavy machine gun. The model is drawn by {@code BreadHmgRenderer}, not the block state. */
public abstract class BreadHmgBlock extends Block implements EntityBlock {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

	public BreadHmgBlock() {
		super(Properties.of().sound(SoundType.METAL).strength(1.0F, 10.0F).noOcclusion().dynamicShape()
				.isRedstoneConductor((s, g, p) -> false));
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

	@Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return TurretFrames.live(level, pos) ? Shapes.empty() : outline(state);
	}

	/** Original collision is empty. On a live turret the outline is empty too, so the carried cell does not stick out. */
	@Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return Shapes.empty();
	}

	protected abstract VoxelShape outline(BlockState state);

	@Override public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable(getDescriptionId() + ".description_0"));
	}

	@Override public boolean hasAnalogOutputSignal(BlockState state) { return true; }

	@Override public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
		return level.getBlockEntity(pos) instanceof net.minecraft.world.Container box
				? AbstractContainerMenu.getRedstoneSignalFromContainer(box) : 0;
	}

	@Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

	@Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
	}

	@Override public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override public BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }

	@Override public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction side) { return true; }

	@Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
		if (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)) return;
		level.scheduleTick(pos, this, 3);
	}

	@Override public void tick(BlockState state, ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
		if (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)) return;
		if (level.getBlockEntity(pos) instanceof BreadHmgGun gun) BreadHmgControl.tick(level, pos, gun);
		level.scheduleTick(pos, this, 3);
	}

	@Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)) return InteractionResult.PASS;
		if (BreadHmgAmmo.isBox(player.getItemInHand(hand))) return BreadHmgAmmo.use(level,pos,player,player.getItemInHand(hand));
		if (player.isShiftKeyDown()) {
			if (player instanceof ServerPlayer sp) NetworkHooks.openScreen(sp, state.getMenuProvider(level, pos), pos);
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		if (player.getItemInHand(hand).isEmpty()) {
			if (player instanceof ServerPlayer sp) BreadHmgControl.mount(sp, pos);
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		return InteractionResult.PASS;
	}

	@Override public net.minecraft.world.MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
		if (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)) return null;
		return level.getBlockEntity(pos) instanceof net.minecraft.world.MenuProvider menu ? menu : null;
	}

	@Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
		if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof BreadHmgGun gun) {
			net.minecraft.world.Containers.dropContents(level, pos, gun.items());
			gun.setOperator(null);
		}
		super.onRemove(state, level, pos, newState, moved);
	}

	@Override public abstract @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state);

	@Override public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return null;
	}
}
