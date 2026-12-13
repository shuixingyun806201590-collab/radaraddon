package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.bread.init.BreadStaticBlocks;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The existing green type-1 model and ID, now backed by the real RCWS gun; old cells start empty. */
public final class LegacyMgRcwsBlock extends MgRcwsBlock {
    public static final BooleanProperty ANIMATED=BooleanProperty.create("animated");
    public LegacyMgRcwsBlock() {registerDefaultState(defaultBlockState().setValue(ANIMATED,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {super.createBlockStateDefinition(builder);builder.add(ANIMATED);}
    @Override public RenderShape getRenderShape(BlockState state) {return state.getValue(ANIMATED)?RenderShape.INVISIBLE:RenderShape.MODEL;}
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx) {
        return com.yourname.radaraddon.turret.TurretFrames.live(level,pos)?Shapes.empty():Block.box(0,0,0,16,24,16);
    }
    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx) {return getShape(state,level,pos,ctx);}
    @Override public void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moved) {
        if(!level.isClientSide&&VsPhysics.isLiveLevel(level))level.scheduleTick(pos,this,1);
    }
    @Override public void tick(BlockState state,ServerLevel level,BlockPos pos,net.minecraft.util.RandomSource random) {activate(level,pos,state);}
    private static BlockState activate(Level level,BlockPos pos,BlockState state) {
        if(!level.isClientSide&&VsPhysics.isLiveLevel(level)&&!state.getValue(ANIMATED)) {
            state=state.setValue(ANIMATED,true);level.setBlock(pos,state,3);
        }
        return state;
    }
    @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        if(!VsPhysics.isLiveLevel(level))return InteractionResult.PASS;
        state=activate(level,pos,state);
        InteractionResult ammo=super.use(state,level,pos,player,hand,hit);
        if(ammo.consumesAction())return ammo;
        if(!player.getItemInHand(hand).isEmpty())return InteractionResult.PASS;
        if(player instanceof ServerPlayer sp&&level instanceof ServerLevel sl)RcwsStationOpener.openFromBlock(sp,sl,pos,pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    public static Block[] validBlocks(Block standard,Block heavy) {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(standard,heavy),
            BreadStaticBlocks.BLOCKS.stream().map(net.minecraftforge.registries.RegistryObject::get).filter(b->b instanceof LegacyMgRcwsBlock)).toArray(Block[]::new);
    }
}
