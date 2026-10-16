package com.yourname.radaraddon.fleet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;

/** Relative linkage survives VS relocation and Create assembly translation. No ticker. */
public class FleetPartBlockEntity extends BlockEntity {
 private BlockPos delta=BlockPos.ZERO;
 public FleetPartBlockEntity(BlockPos pos,BlockState state){super(FleetRegistry.PART_BE.get(),pos,state);}
 public BlockPos root(){return worldPosition.offset(FleetFootprint.rotate(delta,getBlockState().getValue(FleetPartBlock.FACING)));}
 @Override public void onLoad(){super.onLoad();if(level instanceof net.minecraft.server.level.ServerLevel&&com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)&&level.getBlockEntity(worldPosition)==this)level.scheduleTick(worldPosition,getBlockState().getBlock(),20);}
 public void attach(BlockPos d){var facing=getBlockState().getValue(FleetPartBlock.FACING);var inverse=facing==net.minecraft.core.Direction.EAST?net.minecraft.core.Direction.WEST:facing==net.minecraft.core.Direction.WEST?net.minecraft.core.Direction.EAST:facing;delta=FleetFootprint.rotate(d,inverse);setChanged();if(level!=null)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);}
 @Override protected void saveAdditional(CompoundTag n){super.saveAdditional(n);n.putLong("FleetRootDelta",delta.asLong());}
 @Override public void load(CompoundTag n){super.load(n);delta=BlockPos.of(n.getLong("FleetRootDelta"));}
 @Override public CompoundTag getUpdateTag(){return saveWithoutMetadata();}
 @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
