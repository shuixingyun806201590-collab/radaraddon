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
public class FleetLauncherBlock extends BaseEntityBlock {
 public static final DirectionProperty FACING=HorizontalDirectionalBlock.FACING;
 public static final IntegerProperty AMMO=IntegerProperty.create("ammo",0,16);
 public final FleetLauncherKind kind;
 public FleetLauncherBlock(FleetLauncherKind k){super(Properties.of().strength(3,12).sound(SoundType.METAL).noOcclusion());kind=k;registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(AMMO,0));}
 @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING,AMMO);}
 @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
 @Override public BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
 @Override public BlockState mirror(BlockState s,Mirror m){return rotate(s,m.getRotation(s.getValue(FACING)));}
 @Override public int getLightBlock(BlockState s,BlockGetter l,BlockPos p){return 0;}
 @Override public boolean propagatesSkylightDown(BlockState s,BlockGetter l,BlockPos p){return true;}
 @Override public float getShadeBrightness(BlockState s,BlockGetter l,BlockPos p){return 1;}
 @Override public net.minecraft.world.phys.shapes.VoxelShape getOcclusionShape(BlockState s,BlockGetter l,BlockPos p){return net.minecraft.world.phys.shapes.Shapes.empty();}
 @Override public net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,net.minecraft.world.phys.shapes.CollisionContext c){return FleetCollision.shape(s,l,p);}
 @Override public RenderShape getRenderShape(BlockState s){return RenderShape.ENTITYBLOCK_ANIMATED;}
 @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new FleetLauncherBlockEntity(p,s);}
 @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){return l.isClientSide?null:createTickerHelper(t,FleetRegistry.LAUNCHER_BE.get(),FleetLauncherBlockEntity::tickWorld);}
 @Override public InteractionResult use(BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){
  if(!(l.getBlockEntity(p) instanceof FleetLauncherBlockEntity be))return InteractionResult.PASS;
  if(l.isClientSide)return InteractionResult.SUCCESS;
  be.getPersistentData().putUUID("NavalLoader",player.getUUID());
  if((!be.structured||FleetStructure.missing(l,p,s))&&!FleetStructure.fill(l,p,s,player)){
   player.displayClientMessage(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.space_required"),true);return InteractionResult.CONSUME;
  }
  if(player.getItemInHand(hand).getItem()==FleetRegistry.AMMO.get(kind.round).get()){
   if(be.reload()){if(!player.getAbilities().instabuild)player.getItemInHand(hand).shrink(1);}return InteractionResult.CONSUME;
  }
  if(player.isShiftKeyDown())be.selectNext();else if(player.getItemInHand(hand).isEmpty())be.toggleHatch();
  player.displayClientMessage(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.launcher_status",be.selected()+1,be.ammo(),kind.cells,be.busy()?"…":""),true);
  return InteractionResult.CONSUME;
 }
 @Override public void neighborChanged(BlockState s,Level l,BlockPos p,Block b,BlockPos from,boolean moving){
  if(l.isClientSide||!(l.getBlockEntity(p) instanceof FleetLauncherBlockEntity be))return;
  if(be.fillingCampaignStructure)return;
  boolean powered=FleetRedstone.powered(l,p,s);if(powered&&!be.powered)be.request(null,p,p);be.powered=powered;be.setChanged();
 }
 @Override public void onRemove(BlockState s,Level l,BlockPos p,BlockState next,boolean moving){
  if(!s.is(next.getBlock())&&!l.isClientSide)FleetStructure.clear(l,p,s);
  super.onRemove(s,l,p,next,moving);
 }
 @Override public void tick(BlockState s,net.minecraft.server.level.ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){l.getChunkSource().getLightEngine().checkBlock(p);FleetStructure.check(l,p,s);}
 @Override public boolean canConnectRedstone(BlockState s,BlockGetter l,BlockPos p,Direction d){return true;}
}
