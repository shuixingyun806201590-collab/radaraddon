package com.yourname.radaraddon.munitions.kg;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

/** Reserved model cells; no item, inventory, ticking BE or duplicate rack registration. */
public final class KgBayPartBlock extends Block {
    public static final IntegerProperty PART = IntegerProperty.create("part", 1, 119);
    public KgBayPartBlock() {
        super(Properties.of().sound(SoundType.METAL).strength(1f, 10f).noOcclusion().dynamicShape().noLootTable()
                .isRedstoneConductor((s,w,p)->false));
        registerDefaultState(stateDefinition.any().setValue(KgBayBlock.FACING, Direction.NORTH).setValue(PART, 1));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(KgBayBlock.FACING, PART); }
    public static BlockPos anchor(BlockPos pos, BlockState state) {
        int n=state.getValue(PART);
        Direction face=state.getValue(KgBayBlock.FACING);
        return pos.below(n/24).relative(face.getClockWise(), -(n/6%4)).relative(face.getOpposite(), -(n%6));
    }
    private BlockState core(BlockGetter world, BlockPos pos, BlockState state) {
        BlockPos root=anchor(pos,state);
        if (world instanceof Level level && (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level) || !level.hasChunkAt(root))) return Blocks.AIR.defaultBlockState();
        return world.getBlockState(root);
    }
    @Override public RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override public int getLightBlock(BlockState s, BlockGetter w, BlockPos p) { return 0; }
    @Override public VoxelShape getVisualShape(BlockState s, BlockGetter w, BlockPos p, CollisionContext c) { return Shapes.empty(); }
    @Override public VoxelShape getShape(BlockState s, BlockGetter w, BlockPos p, CollisionContext c) {
        BlockState core=core(w,p,s);
        return core.getBlock() instanceof KgBayBlock ? KgBayShapes.shape(core,s.getValue(PART),false,c) : Shapes.empty();
    }
    @Override public VoxelShape getCollisionShape(BlockState s, BlockGetter w, BlockPos p, CollisionContext c) {
        BlockState core=core(w,p,s);
        return core.getBlock() instanceof KgBayBlock ? KgBayShapes.shape(core,s.getValue(PART),true,c) : Shapes.empty();
    }
    @Override public InteractionResult use(BlockState s, Level w, BlockPos p, Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos root=anchor(p,s); BlockState core=w.getBlockState(root);
        return core.getBlock() instanceof KgBayBlock bay ? bay.use(core,w,root,player,hand,hit) : InteractionResult.PASS;
    }
    @Override public void onPlace(BlockState s, Level w, BlockPos p, BlockState old, boolean moving) {
        if (!w.isClientSide() && old.getBlock()!=this) w.scheduleTick(p,this,2);
    }
    @Override public void neighborChanged(BlockState s, Level w, BlockPos p, Block block, BlockPos from, boolean moving) {
        if (!w.isClientSide()) w.scheduleTick(p,this,2);
    }
    @Override public void tick(BlockState s, ServerLevel w, BlockPos p, RandomSource random) {
        BlockPos root=anchor(p,s);
        if (!w.hasChunkAt(root)) return;
        BlockState core=w.getBlockState(root);
        if (!(core.getBlock() instanceof KgBayBlock) || core.getValue(KgBayBlock.FACING)!=s.getValue(KgBayBlock.FACING)) w.removeBlock(p,false);
    }
    @Override public void onRemove(BlockState s, Level w, BlockPos p, BlockState next, boolean moving) {
        // Schedule rather than recurse: core teardown is removing many matching parts in this call stack.
        if (!w.isClientSide() && next.getBlock()!=this && !moving) {
            BlockPos root=anchor(p,s);
            if (w.hasChunkAt(root) && w.getBlockState(root).getBlock() instanceof KgBayBlock) {
                // The core checks completeness after this mutation; removal drops the core and ammunition once.
                if (w.getBlockEntity(root) instanceof KgBayBlockEntity be && !be.reserving) be.broken=true;
                w.scheduleTick(root,w.getBlockState(root).getBlock(),1);
            }
        }
        super.onRemove(s,w,p,next,moving);
    }
    @Override public void playerWillDestroy(Level w, BlockPos p, BlockState s, Player player) {
        BlockPos root=anchor(p,s);
        if (!w.isClientSide() && w.hasChunkAt(root) && w.getBlockState(root).getBlock() instanceof KgBayBlock)
            w.destroyBlock(root,!player.isCreative(),player);
        super.playerWillDestroy(w,p,s,player);
    }
    @Override public BlockState rotate(BlockState s, Rotation r) { return s.setValue(KgBayBlock.FACING,r.rotate(s.getValue(KgBayBlock.FACING))); }
    @Override public BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(KgBayBlock.FACING))); }
}
