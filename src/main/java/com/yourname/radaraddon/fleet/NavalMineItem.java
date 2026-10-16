package com.yourname.radaraddon.fleet;

import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;

public final class NavalMineItem extends Item {
 public NavalMineItem(){super(new Properties().stacksTo(16));}
 @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
  ItemStack stack=player.getItemInHand(hand);
  BlockHitResult hit=getPlayerPOVHitResult(level,player,ClipContext.Fluid.SOURCE_ONLY);
  BlockPos at=hit.getBlockPos();
  if(hit.getType()!=HitResult.Type.BLOCK||!level.hasChunkAt(at)||!level.getFluidState(at).is(FluidTags.WATER)
    ||!level.mayInteract(player,at)||!player.mayUseItemAt(at,hit.getDirection(),stack))return InteractionResultHolder.fail(stack);
  if(!level.isClientSide){
   NavalMineEntity mine=FleetRegistry.CONTACT_MINE.get().create(level);
   if(mine==null)return InteractionResultHolder.fail(stack);
   mine.setPos(at.getX()+.5,at.getY()+.1,at.getZ()+.5);mine.setOwner(player);
   if(!level.noCollision(mine)||!level.addFreshEntity(mine))return InteractionResultHolder.fail(stack);
   if(!player.getAbilities().instabuild)stack.shrink(1);
  }
  return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
 }
 @Override public void appendHoverText(ItemStack s,Level l,java.util.List<net.minecraft.network.chat.Component> lines,TooltipFlag f){
  lines.add(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.contact_mine_help"));
 }
 @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c){c.accept(new com.yourname.radaraddon.fleet.client.FleetItemExtension());}
}
