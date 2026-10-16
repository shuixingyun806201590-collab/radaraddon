package com.yourname.radaraddon.fleet;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
public final class MineRailBlock extends BaseEntityBlock {
 public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
 public final MineRailKind kind;
 public MineRailBlock(MineRailKind k){super(Properties.of().strength(3,12).sound(SoundType.METAL).noOcclusion());kind=k;registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH));}
 @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING);}
 @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection());}
 @Override public BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
 @Override public BlockState mirror(BlockState s,Mirror m){return s.rotate(m.getRotation(s.getValue(FACING)));}
 @Override public net.minecraft.world.level.material.PushReaction getPistonPushReaction(BlockState s){return net.minecraft.world.level.material.PushReaction.BLOCK;}
 @Override public RenderShape getRenderShape(BlockState s){return RenderShape.ENTITYBLOCK_ANIMATED;}
 @Override public VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return Shapes.box(.02,0,.02,.98,.20,.98);}
 @Override public boolean canConnectRedstone(BlockState s,BlockGetter l,BlockPos p,Direction d){return true;}
 @Override public boolean propagatesSkylightDown(BlockState s,BlockGetter l,BlockPos p){return true;}
 @Override public int getLightBlock(BlockState s,BlockGetter l,BlockPos p){return 0;}
 @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new MineRailBlockEntity(p,s);}
 @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){return l.isClientSide?null:createTickerHelper(t,FleetRegistry.MINE_RAIL_BE.get(),MineRailBlockEntity::tick);}
 @Override public InteractionResult use(BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){
  if(!(l.getBlockEntity(p) instanceof MineRailBlockEntity be)||!l.mayInteract(player,p))return InteractionResult.PASS;
  if(l.isClientSide)return InteractionResult.SUCCESS;
  var stack=player.getItemInHand(hand);
  if(stack.is(FleetRegistry.CONTACT_AMMO.get())&&be.reload(player.getUUID())){if(!player.getAbilities().instabuild)stack.shrink(1);}
  else if(stack.isEmpty())player.displayClientMessage(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.rail_status",be.loaded()?1:0,be.busy()?"…":"✓"),true);
  return InteractionResult.CONSUME;
 }
 @Override public void neighborChanged(BlockState s,Level l,BlockPos p,Block b,BlockPos from,boolean moving){
  if(!l.isClientSide&&l.getBlockEntity(p) instanceof MineRailBlockEntity be)be.redstone(l.hasNeighborSignal(p));
 }
 @Override public void onRemove(BlockState s,Level l,BlockPos p,BlockState next,boolean moving){
  if(!s.is(next.getBlock())&&l.getBlockEntity(p) instanceof MineRailBlockEntity be){
   if(!l.isClientSide&&be.loaded())popResource(l,p,new net.minecraft.world.item.ItemStack(FleetRegistry.CONTACT_AMMO.get()));
   be.cancel();
  }
  super.onRemove(s,l,p,next,moving);
 }
}
