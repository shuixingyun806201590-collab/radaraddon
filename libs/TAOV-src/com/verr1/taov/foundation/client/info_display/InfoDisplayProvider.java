package com.verr1.taov.foundation.client.info_display;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity;
import com.verr1.taov.blocks.player_helm.PlayerHelmKineticPortalBlockEntity;
import com.verr1.taov.blocks.ship_stock_container.ShipStockContainerBlockEntity;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import java.awt.Color;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.fluids.IFluidTank;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;

public interface InfoDisplayProvider<T extends BlockEntity> {
   Set<InfoDisplayProvider<?>> REGISTRY = new HashSet<>();

   boolean canProcess(BlockEntity var1);

   Class<T> clazz();

   GridGuiObject<T> get(T var1);

   default GridGuiObject<T> castGet(BlockEntity blockEntity) {
      return this.clazz().isAssignableFrom(blockEntity.getClass()) ? this.get((T)blockEntity) : null;
   }

   @Nullable
   static GridGuiObject<?> autoGet(BlockEntity blockEntity) {
      InfoDisplayProvider<?> provider = REGISTRY.stream().filter(p -> p.canProcess(blockEntity)).findAny().orElse(null);
      return provider == null ? generic(blockEntity) : provider.castGet(blockEntity);
   }

   @Nullable
   static GridGuiObject<?> generic(BlockEntity blockEntity) {
      if (blockEntity instanceof IFluidTank fluidTank) {
         return new FluidGridGuiObject((T)fluidTank, new ItemStack(blockEntity.m_58900_().m_60734_()), 0);
      } else {
         return blockEntity instanceof InfoProvider prov ? new GeneralInfoProvGuiObject((T)prov, prov.infoRenderedStack(), 0) : null;
      }
   }

   static void register() {
      REGISTRY.add(ofKinetic(TaovMainBlocks.PLAYER_HELM_KINETIC_PORTAL::asStack, 0, PlayerHelmKineticPortalBlockEntity.class));
      REGISTRY.add(ofKinetic(AllBlocks.MECHANICAL_ARM::asStack, 0, (Class<T>)ArmBlockEntity.class));
      REGISTRY.add(ofType((Class<T>)FixedCannonMountBlockEntity.class, FixCannonMountGuiObject::new));
      REGISTRY.add(ofType((Class<T>)CannonMountBlockEntity.class, CannonMountGuiObject::new));
      REGISTRY.add(ofType((Class<T>)DepotBlockEntity.class, DepotGuiObject::new));
      REGISTRY.add(ofType((Class<T>)ShipStockContainerBlockEntity.class, StockContainerGuiObject::new));
      REGISTRY.add(ofType((Class<T>)PlayerHelmBlockEntity.class, HelmGridGuiObject::new));
   }

   static <T extends BlockEntity> InfoDisplayProvider<T> ofType(final Class<T> clazz, final Function<T, GridGuiObject<T>> factory) {
      return new InfoDisplayProvider<T>() {
         @Override
         public Class<T> clazz() {
            return clazz;
         }

         @Override
         public boolean canProcess(BlockEntity be) {
            return this.clazz().isAssignableFrom(be.getClass());
         }

         @Override
         public GridGuiObject<T> get(T blockEntity) {
            return factory.apply(blockEntity);
         }
      };
   }

   static <T extends KineticBlockEntity> InfoDisplayProvider<T> ofKinetic(Supplier<ItemStack> stack, int priority, Class<T> beClazz) {
      return ofType(beClazz, kinetic(stack, priority, beClazz));
   }

   static <T extends BlockEntity & IFluidTank> InfoDisplayProvider<T> ofFluid(ItemStack stack, int priority, Class<T> beClazz) {
      return ofType(beClazz, fluid(stack, priority, beClazz));
   }

   static <T extends BlockEntity & IFluidTank> Function<T, GridGuiObject<T>> fluid(ItemStack stack, int priority, Class<T> beClazz) {
      return be -> new GridGuiObject<T>(be.m_58899_()) {
            @Override
            protected ItemStack renderStack() {
               return stack;
            }

            @Override
            protected Color barColor() {
               return Color.GREEN;
            }

            @Override
            protected int layoutPriority() {
               return priority;
            }

            @Override
            protected Class<T> clazz() {
               return beClazz;
            }

            @Override
            protected float numberProgress(@Nullable T blockEntity) {
               return -1.0F;
            }

            @Override
            protected int barProgress(@Nullable T blockEntity) {
               float speed = blockEntity != null ? (float)((IFluidTank)blockEntity).getFluidAmount() / (float)((IFluidTank)blockEntity).getCapacity() : 0.0F;
               return speed >= 1.0F ? 100 : (int)(speed * 100.0F);
            }
         };
   }

   static <T extends KineticBlockEntity> Function<T, GridGuiObject<T>> kinetic(Supplier<ItemStack> stack, int priority, Class<T> beClazz) {
      return be -> new GridGuiObject<T>(be.m_58899_()) {
            @Override
            protected ItemStack renderStack() {
               return stack.get();
            }

            @Override
            protected Color barColor() {
               return Color.GREEN;
            }

            @Override
            protected int layoutPriority() {
               return priority;
            }

            protected float numberProgress(@Nullable T blockEntity) {
               return 0.0F;
            }

            @Override
            protected Class<T> clazz() {
               return beClazz;
            }

            protected int barProgress(@Nullable T blockEntity) {
               float speed = blockEntity != null ? blockEntity.getSpeed() / 256.0F : 0.0F;
               return speed >= 1.0F ? 100 : (int)(speed * 100.0F);
            }
         };
   }
}
