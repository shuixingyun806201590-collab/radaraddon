package com.yourname.radaraddon.fleet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

/** Invisible collision/selection cell. Only the controller owns inventory and loot. */
public class FleetPartBlock extends BaseEntityBlock {
 public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING=HorizontalDirectionalBlock.FACING;
 public FleetPartBlock(){super(Properties.of().strength(3,12).noOcclusion().noLootTable());registerDefaultState(stateDefinition.any().setValue(FACING,net.minecraft.core.Direction.NORTH));}
 @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block,BlockState> b){b.add(FACING);}
 @Override public BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
 @Override public BlockState mirror(BlockState s,Mirror m){return rotate(s,m.getRotation(s.getValue(FACING)));}
 @Override public int getLightBlock(BlockState s,BlockGetter l,BlockPos p){return 0;}
 @Override public boolean propagatesSkylightDown(BlockState s,BlockGetter l,BlockPos p){return true;}
 @Override public float getShadeBrightness(BlockState s,BlockGetter l,BlockPos p){return 1;}
 @Override public net.minecraft.world.phys.shapes.VoxelShape getOcclusionShape(BlockState s,BlockGetter l,BlockPos p){return net.minecraft.world.phys.shapes.Shapes.empty();}
 @Override public net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,net.minecraft.world.phys.shapes.CollisionContext c){return FleetCollision.shape(s,l,p);}
 @Override public RenderShape getRenderShape(BlockState s){return RenderShape.INVISIBLE;}
 @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new FleetPartBlockEntity(p,s);}
 @Override public InteractionResult use(BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){
  if(l.getBlockEntity(p) instanceof FleetPartBlockEntity part&&l.hasChunkAt(part.root())){
   BlockState root=l.getBlockState(part.root());if(root.getBlock() instanceof FleetLauncherBlock block)return block.use(root,l,part.root(),player,hand,hit);
  }
  return InteractionResult.PASS;
 }
 @Override public void neighborChanged(BlockState s,Level l,BlockPos p,Block source,BlockPos from,boolean moving){
  if(!l.isClientSide&&l.getBlockEntity(p) instanceof FleetPartBlockEntity part&&l.hasChunkAt(part.root())){
   BlockState root=l.getBlockState(part.root());if(root.getBlock() instanceof FleetLauncherBlock block)block.neighborChanged(root,l,part.root(),source,from,moving);
  }
 }
 @Override public boolean canConnectRedstone(BlockState s,BlockGetter l,BlockPos p,net.minecraft.core.Direction d){return true;}
 @Override public void onRemove(BlockState s,Level l,BlockPos p,BlockState next,boolean moving){
  if(!s.is(next.getBlock())&&!l.isClientSide&&l.getBlockEntity(p) instanceof FleetPartBlockEntity part){
   BlockPos root=part.root();if(l.hasChunkAt(root)&&l.getBlockState(root).getBlock() instanceof FleetLauncherBlock block)l.scheduleTick(root,block,1);
  }
  super.onRemove(s,l,p,next,moving);
 }
 @Override public void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moving){if(!l.isClientSide)l.scheduleTick(p,this,20);}
 @Override public void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource random){
  l.getChunkSource().getLightEngine().checkBlock(p);
  if(l.getBlockEntity(p) instanceof FleetPartBlockEntity part){
   if(!l.hasChunkAt(part.root())){l.scheduleTick(p,this,20);return;}
   if(!(l.getBlockState(part.root()).getBlock() instanceof FleetLauncherBlock))l.removeBlock(p,false);
  }
 }
}
