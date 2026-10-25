package com.verr1.taov.items.loader;

import com.verr1.taov.blocks.loader.ReloadLoaderBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public abstract class ReloadLoaderBoundItem extends Item {
   private static final String BOUND_LOADER_POS = "BoundReloadLoaderPos";
   private static final String BOUND_LOADER_DIMENSION = "BoundReloadLoaderDimension";

   protected ReloadLoaderBoundItem(Properties properties) {
      super(properties);
   }

   protected void bind(ItemStack stack, ServerLevel level, BlockPos pos) {
      CompoundTag tag = stack.m_41784_();
      tag.m_128356_("BoundReloadLoaderPos", pos.m_121878_());
      tag.m_128359_("BoundReloadLoaderDimension", level.m_46472_().m_135782_().toString());
   }

   protected void clearBinding(ItemStack stack) {
      CompoundTag tag = stack.m_41783_();
      if (tag != null) {
         tag.m_128473_("BoundReloadLoaderPos");
         tag.m_128473_("BoundReloadLoaderDimension");
      }
   }

   @Nullable
   protected ReloadLoaderBoundItem.BoundLoader resolveBoundLoader(ItemStack stack, Player player) {
      ReloadLoaderBoundItem.BoundLoader boundLoader = this.readBoundLoader(stack);
      if (boundLoader != null && player.m_20194_() != null) {
         ResourceLocation dimensionId = ResourceLocation.m_135820_(boundLoader.dimensionId());
         if (dimensionId == null) {
            this.clearBinding(stack);
            return null;
         } else {
            ResourceKey<Level> levelKey = ResourceKey.m_135785_(Registries.f_256858_, dimensionId);
            ServerLevel serverLevel = player.m_20194_().m_129880_(levelKey);
            if (serverLevel == null) {
               this.clearBinding(stack);
               return null;
            } else if (serverLevel.m_7702_(boundLoader.pos()) instanceof ReloadLoaderBlockEntity loader) {
               return new ReloadLoaderBoundItem.BoundLoader(boundLoader.dimensionId(), boundLoader.pos(), serverLevel, loader);
            } else {
               this.clearBinding(stack);
               return null;
            }
         }
      } else {
         return null;
      }
   }

   @Nullable
   protected ReloadLoaderBoundItem.BoundLoader readBoundLoader(ItemStack stack) {
      CompoundTag tag = stack.m_41783_();
      return tag != null && tag.m_128441_("BoundReloadLoaderPos") && tag.m_128441_("BoundReloadLoaderDimension")
         ? new ReloadLoaderBoundItem.BoundLoader(
            tag.m_128461_("BoundReloadLoaderDimension"), BlockPos.m_122022_(tag.m_128454_("BoundReloadLoaderPos")), null, null
         )
         : null;
   }

   protected static record BoundLoader(String dimensionId, BlockPos pos, @Nullable ServerLevel level, @Nullable ReloadLoaderBlockEntity loader) {
   }
}
