package com.verr1.taov.blocks.loader;

import net.minecraft.world.item.ItemStack;

public final class ReloadCooldowns {
   private static final int SINGLE_ITEM_BASE_COOLDOWN = 20;
   private static final int SMALL_STACK_BASE_COOLDOWN = 8;
   private static final int LARGE_STACK_BASE_COOLDOWN = 4;

   private ReloadCooldowns() {
   }

   public static int getCooldown(ReloadTransferContext context) {
      if (context != null && !context.transferredStack().m_41619_()) {
         ItemStack stack = context.transferredStack();

         int perItemCooldown = switch (stack.m_41741_()) {
            case 0, 1 -> 20;
            default -> stack.m_41741_() <= 16 ? 8 : 4;
         };
         return perItemCooldown * Math.max(1, stack.m_41613_());
      } else {
         return 0;
      }
   }

   public static int getSourceCooldown(ReloadTransferContext context) {
      if (context != null && !context.transferredStack().m_41619_()) {
         ItemStack stack = context.transferredStack();

         int perItemCooldown = switch (stack.m_41741_()) {
            case 0, 1 -> 20;
            default -> stack.m_41741_() <= 16 ? 8 : 4;
         };
         return perItemCooldown * Math.max(1, stack.m_41613_());
      } else {
         return 0;
      }
   }

   public static int getDestCooldown(ReloadTransferContext context) {
      if (context != null && !context.transferredStack().m_41619_()) {
         ItemStack stack = context.transferredStack();

         int perItemCooldown = switch (stack.m_41741_()) {
            case 0, 1 -> 20;
            default -> stack.m_41741_() <= 16 ? 8 : 4;
         };
         return perItemCooldown * Math.max(1, stack.m_41613_());
      } else {
         return 0;
      }
   }
}
