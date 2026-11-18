package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.CrewContent;
import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-L1 (PL-027): the carousel autoloader, a 3 x 3 x 1 footprint (user 11-18: "这种起码都有3x3x1那么大"). One block with a
 * {@code part} state (0..8, {@link CrewAutoloaderRules#partOffset}); the centre ({@link CrewAutoloaderRules#CENTER}) carries the
 * block entity (storage, cycle, drawing), the eight others only point at it. Placing the item puts all nine, centred on the
 * clicked cell, facing the player's way (= the gun's); refused with a hint unless all nine cells are free. Breaking (or blowing
 * up) any cell removes all nine and drops ONE item (loot: centre only) plus the rounds inside (the centre's block entity).
 * <p>
 * No block model (drawn by the centre's block entity renderer, which turns with the turret - TK-022 "renderTurn"), so no
 * {@code carried} state is needed. Live in an active turret (turret_live, every part - one block id): empty shape, the
 * turret's stand-in cells take the hits / clicks (dynamicShape). Right click any cell with a round: into a free carousel cell.
 * Top-level.
 */
public final class CrewAutoloaderBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, CrewAutoloaderRules.PARTS - 1);

    public CrewAutoloaderBlock() {
        super(Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion().dynamicShape());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, CrewAutoloaderRules.CENTER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, PART);
    }

    /** The centre cell of the autoloader {@code state} at {@code pos} belongs to. */
    public static BlockPos center(BlockPos pos, BlockState state) {
        int[] o = CrewAutoloaderRules.partOffset(state.getValue(PART));
        return pos.offset(-o[0], 0, -o[1]);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos c = ctx.getClickedPos();
        boolean[] free = new boolean[CrewAutoloaderRules.PARTS];
        for (int p = 0; p < free.length; p++) {
            int[] o = CrewAutoloaderRules.partOffset(p);
            BlockPos at = c.offset(o[0], 0, o[1]);
            free[p] = p == CrewAutoloaderRules.CENTER || level.isInWorldBounds(at) && level.getBlockState(at).canBeReplaced(ctx);
        }
        if (!CrewAutoloaderRules.footprintFree(free)) {
            Player pl = ctx.getPlayer();
            if (pl != null && !level.isClientSide()) pl.displayClientMessage(Component.translatable("crew.radaraddon.autoloader_no_room"), true);
            return null;
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection()).setValue(PART, CrewAutoloaderRules.CENTER);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide() || state.getValue(PART) != CrewAutoloaderRules.CENTER) return;
        for (int p = 0; p < CrewAutoloaderRules.PARTS; p++) {
            if (p == CrewAutoloaderRules.CENTER) continue;
            int[] o = CrewAutoloaderRules.partOffset(p);
            level.setBlock(pos.offset(o[0], 0, o[1]), state.setValue(PART, p), Block.UPDATE_ALL);
        }
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return TurretFrames.live(level, pos) ? Shapes.empty() : Shapes.block();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == CrewAutoloaderRules.CENTER ? new CrewAutoloaderBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return type == CrewContent.AUTOLOADER_BE ? (l, p, s, be) -> ((CrewAutoloaderBlockEntity) be).tick() : null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(center(pos, state)) instanceof CrewAutoloaderBlockEntity be)) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty()) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (be.insertByHand(held)) {
            if (!player.getAbilities().instabuild) held.shrink(1);
            return InteractionResult.CONSUME;
        }
        player.displayClientMessage(Component.translatable("crew.radaraddon.autoloader_full"), true);
        return InteractionResult.CONSUME;
    }

    /**
     * A player breaks any cell: the whole autoloader goes. Only here and on explosions - NOT in {@code onRemove}: a VS ship
     * assembly / Create move removes the cells one by one through onRemove too (bench run 11-18: a part's onRemove took the
     * centre with it during {@code createNewShipWithBlocks}, the autoloader never reached the ship). The centre is destroyed with
     * its drops (its loot is the one item; its own onRemove drops the rounds), the other parts are cleared without loot.
     */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide()) removeAll(level, pos, state, !player.getAbilities().instabuild);
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
        if (!level.isClientSide()) removeAll(level, pos, state, true);
        super.onBlockExploded(state, level, pos, explosion);
    }

    /** Every other cell of the autoloader {@code pos} belongs to: the centre destroyed (drops: the item + the rounds), parts cleared. */
    private void removeAll(Level level, BlockPos pos, BlockState state, boolean drops) {
        BlockPos c = center(pos, state);
        for (int p = 0; p < CrewAutoloaderRules.PARTS; p++) {
            int[] o = CrewAutoloaderRules.partOffset(p);
            BlockPos at = c.offset(o[0], 0, o[1]);
            if (at.equals(pos)) continue;
            BlockState s = level.getBlockState(at);
            if (!s.is(this) || s.getValue(PART) != p) continue;
            if (p == CrewAutoloaderRules.CENTER) level.destroyBlock(at, drops);
            else level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    /** The centre removed with its block entity still there (broken, blown): the rounds come out. */
    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof CrewAutoloaderBlockEntity be) be.dropAll();
        super.onRemove(state, level, pos, next, moving);
    }
}
