package com.verr1.taov.blocks.rocket_rack.multiple;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketBlockItem;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.rocket_rack.hispeed_rocket.HiSpeedRocketBlockItem;
import com.verr1.taov.index.TaovEntities;
import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.FuzedProjectileBlockItem;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;

public class RocketPodInternalInventory {
   public static final String NBT_KEY = "pod_inv";
   private static final String STACK_TOP_INDEX = "size";
   private static final int MAX_SIZE = 9;
   public CompoundTag data;

   RocketPodInternalInventory(CompoundTag data) {
      this.data = data;
   }

   private String keyOf(int index) {
      return "slot_" + index;
   }

   private ItemStack stackOf(int index) {
      String key = this.keyOf(index);
      return this.data.m_128441_(key) ? ItemStack.m_41712_(this.data.m_128469_(key)) : ItemStack.f_41583_;
   }

   private int topIndex() {
      return this.data.m_128451_("size") - 1;
   }

   public ItemStack peek() {
      int top = this.topIndex();
      return top < 0 ? ItemStack.f_41583_ : this.stackOf(top);
   }

   public boolean isEmpty() {
      return this.peek().m_41619_();
   }

   public int size() {
      return this.topIndex();
   }

   public ItemStack push(ItemStack stack, boolean simulate) {
      if (stack.m_41613_() <= 0) {
         return stack;
      } else {
         int top = this.topIndex() + 1;
         if (top >= 9) {
            return stack;
         } else if (!simulate) {
            ItemStack toPush = stack.m_41777_();
            toPush.m_41764_(1);
            this.data.m_128405_("size", top + 1);
            String key = this.keyOf(top);
            this.data.m_128365_(key, toPush.serializeNBT());
            ItemStack result = stack.m_41777_();
            result.m_41774_(1);
            return result.m_41613_() <= 0 ? ItemStack.f_41583_ : result;
         } else {
            ItemStack result = stack.m_41777_();
            result.m_41774_(1);
            return result.m_41613_() <= 0 ? ItemStack.f_41583_ : result;
         }
      }
   }

   public ItemStack pop(boolean simulate) {
      int top = this.topIndex();
      if (top < 0) {
         return ItemStack.f_41583_;
      } else {
         String key = this.keyOf(top);
         ItemStack stack = this.stackOf(top);
         if (!simulate) {
            this.data.m_128473_(key);
            this.data.m_128405_("size", top);
            return stack;
         } else {
            return stack.m_41777_();
         }
      }
   }

   public CompoundTag serialize() {
      return this.data;
   }

   public static EntityType<? extends AbstractCannonProjectile> getType(ItemStack stack) {
      if (stack.m_41720_() instanceof AbstractRackedRocketBlockItem<?> r) {
         return r.getAssociatedEntityType();
      } else {
         return stack.m_41720_() instanceof HiSpeedRocketBlockItem h ? (EntityType)TaovEntities.HISPEED_ROCKET.get() : null;
      }
   }

   public List<BlockState> getRenderedStates() {
      int size = this.topIndex() + 1;
      BlockState[] states = new BlockState[size];

      for (int i = 0; i < size; i++) {
         BlockState state = getRenderedState(this.stackOf(i));
         states[i] = state == null ? Blocks.f_50016_.m_49966_() : state;
      }

      return Arrays.asList(states);
   }

   public static BlockState getRenderedState(ItemStack stack) {
      return stack.m_41720_() instanceof FuzedProjectileBlockItem r ? r.m_40614_().m_49966_() : null;
   }

   @Nullable
   public static AbstractCannonProjectile createEntity(ItemStack stack, ServerLevel level) {
      EntityType<? extends AbstractCannonProjectile> ty = getType(stack);
      if (ty == null) {
         return null;
      } else {
         AbstractCannonProjectile proj = (AbstractCannonProjectile)ty.m_20615_(level);
         ItemStack tracer = ProjectileBlock.getTracerFromItemStack(stack);
         ItemStack fuze = FuzedProjectileBlock.getFuzeFromItemStack(stack);
         if (proj != null) {
            try {
               proj.getClass().getMethod("setFuze", ItemStack.class).invoke(proj, fuze);
               proj.getClass().getMethod("setLifetime", int.class).invoke(proj, 200);
               proj.getClass().getMethod("setTracer", ItemStack.class).invoke(proj, tracer);
            } catch (Exception var7) {
               TaovMod.LOGGER.error("Fuck Fuzes");
            }
         }

         return proj;
      }
   }

   public static RocketPodInternalInventory deserialize(CompoundTag tag) {
      return new RocketPodInternalInventory(tag);
   }
}
