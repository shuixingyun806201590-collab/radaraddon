package com.verr1.taov.blocks.rocket_rack.multiple;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketBlockItem;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.rocket_rack.single.RocketRackBlock;
import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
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

   public List<BlockState> getRenderedStates() {
      int size = this.topIndex() + 1;
      BlockState[] states = new BlockState[size];

      for (int i = 0; i < size; i++) {
         BlockState state = RocketRackBlock.getRenderedState(this.stackOf(i));
         states[i] = state == null ? Blocks.f_50016_.m_49966_() : state;
      }

      return Arrays.asList(states);
   }

   public ItemStack push(ItemStack stack, boolean simulate) {
      if (!RocketRackBlock.isRocket(stack)) {
         return stack;
      } else if (stack.m_41613_() <= 0) {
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

   @Nullable
   public static AbstractRackedProjectile createEntity(ItemStack stack, ServerLevel level) {
      if (stack.m_41720_() instanceof AbstractRackedRocketBlockItem<?> r) {
         EntityType<? extends AbstractRackedProjectile> ty = r.getAssociatedEntityType();
         AbstractRackedProjectile proj = (AbstractRackedProjectile)ty.m_20615_(level);
         ItemStack tracer = ProjectileBlock.getTracerFromItemStack(stack);
         ItemStack fuze = FuzedProjectileBlock.getFuzeFromItemStack(stack);
         if (proj != null) {
            try {
               proj.getClass().getMethod("setFuze", ItemStack.class).invoke(proj, fuze);
            } catch (Exception var8) {
               TaovMod.LOGGER.error("Fuck Fuzes");
            }

            proj.setLifetime(200);
            proj.setTracer(tracer);
         }

         return proj;
      } else {
         return null;
      }
   }

   public static RocketPodInternalInventory deserialize(CompoundTag tag) {
      return new RocketPodInternalInventory(tag);
   }
}
