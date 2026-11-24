package com.verr1.taov.items.schematic;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.compact.vmod.VModCompact;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public class SchematicItem extends Item {
   public static final String VMOD_KEY = "vschem";

   public SchematicItem(Properties property) {
      super(property);
   }

   @NotNull
   public InteractionResultHolder<ItemStack> m_7203_(@NotNull Level world, @NotNull Player player, @NotNull InteractionHand handIn) {
      ItemStack stack = player.m_21120_(handIn);
      if (world.f_46443_) {
         return InteractionResultHolder.m_19098_(stack);
      } else {
         ServerPlayer serverPlayer = (ServerPlayer)player;
         HitResult h = player.m_19907_(30.0, 1.0F, false);
         Vector3d position = ValkyrienSkies.toJOML(h.m_82450_());
         String vschem = stack.m_41784_().m_128461_("vschem");
         boolean placed = VModCompact.place(vschem, serverPlayer, (ServerLevel)world, position);
         if (placed && !player.m_7500_()) {
            stack.m_41774_(1);
            player.m_21008_(handIn, stack.m_41613_() == 0 ? ItemStack.f_41583_ : stack);
         }

         return InteractionResultHolder.m_19090_(stack);
      }
   }
}
