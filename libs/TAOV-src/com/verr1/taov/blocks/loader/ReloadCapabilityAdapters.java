package com.verr1.taov.blocks.loader;

import com.simibubi.create.AllBlockEntityTypes;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

public final class ReloadCapabilityAdapters {
   private static final Set<BlockEntityType<?>> WHITE_LISTED = new HashSet<>();
   private static final Set<Supplier<BlockEntityType<?>>> WHITE_LISTED_PROV = new HashSet<>(Set.of(AllBlockEntityTypes.DEPOT::get));

   private ReloadCapabilityAdapters() {
   }

   public static boolean whiteListed(BlockEntity blockEntity) {
      if (WHITE_LISTED.isEmpty() && !WHITE_LISTED_PROV.isEmpty()) {
         WHITE_LISTED_PROV.forEach(p -> WHITE_LISTED.add(p.get()));
      }

      return WHITE_LISTED.contains(blockEntity.m_58903_());
   }

   @Nullable
   public static ReloadSrc wrapSource(@Nullable BlockEntity blockEntity) {
      if (blockEntity == null) {
         return null;
      } else if (blockEntity instanceof ReloadSrc) {
         return (ReloadSrc)blockEntity;
      } else if (!whiteListed(blockEntity)) {
         return null;
      } else {
         IItemHandler handler = resolveItemHandler(blockEntity);
         return handler == null ? null : new ReloadCapabilityAdapters.ItemHandlerReloadSource(handler);
      }
   }

   @Nullable
   public static ReloadDest wrapDestination(@Nullable BlockEntity blockEntity) {
      if (blockEntity == null) {
         return null;
      } else if (blockEntity instanceof ReloadDest) {
         return (ReloadDest)blockEntity;
      } else if (!whiteListed(blockEntity)) {
         return null;
      } else {
         IItemHandler handler = resolveItemHandler(blockEntity);
         return handler == null ? null : new ReloadCapabilityAdapters.ItemHandlerReloadDestination(handler);
      }
   }

   @Nullable
   private static IItemHandler resolveItemHandler(BlockEntity blockEntity) {
      IItemHandler unsided = resolve(blockEntity.getCapability(ForgeCapabilities.ITEM_HANDLER, null));
      if (unsided != null) {
         return unsided;
      } else {
         for (Direction direction : Direction.values()) {
            IItemHandler sided = resolve(blockEntity.getCapability(ForgeCapabilities.ITEM_HANDLER, direction));
            if (sided != null) {
               return sided;
            }
         }

         return null;
      }
   }

   @Nullable
   private static IItemHandler resolve(LazyOptional<IItemHandler> capability) {
      return (IItemHandler)capability.resolve().orElse(null);
   }

   private static record ItemHandlerReloadDestination(IItemHandler handler) implements ReloadDest {
      @Override
      public boolean canBeReloaded() {
         return true;
      }

      @Nullable
      @Override
      public IItemHandler getReloadDestHandler() {
         return this.handler;
      }
   }

   private static record ItemHandlerReloadSource(IItemHandler handler) implements ReloadSrc {
      @Nullable
      @Override
      public IItemHandler getReloadSourceHandler() {
         return this.handler;
      }
   }
}
