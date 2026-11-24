package com.verr1.taov.items.ballistic_displayer;

import com.verr1.taov.items.TaovGenericBlockItem;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class BallisticHelmetItem extends TaovGenericBlockItem implements Equipable {
   public static final String KEY_ROOT = "Ballistics";
   public static final String KEY_V0 = "v0";
   public static final String KEY_DRAG = "drag";
   public static final String KEY_GRAVITY = "gravity";

   public BallisticHelmetItem(Block block, Properties props) {
      super(block, props);
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      if (level.f_46443_) {
         this.displayScreen(level, player, hand, stack);
      } else {
         player.m_5661_(Component.m_237115_("item.taov_core.ballistic_helmet.open_client"), true);
      }

      return InteractionResultHolder.m_19092_(stack, level.f_46443_);
   }

   @OnlyIn(Dist.CLIENT)
   public void displayScreen(Level level, Player player, InteractionHand hand, ItemStack stack) {
      Minecraft.m_91087_().m_91152_(new BallisticHelmetScreen(stack));
   }

   public static boolean isEquippedOnHead(Player p, ItemStack s) {
      return p.m_6844_(EquipmentSlot.HEAD) == s;
   }

   @NotNull
   public EquipmentSlot m_40402_() {
      return EquipmentSlot.HEAD;
   }

   @NotNull
   public SoundEvent m_150681_() {
      return ArmorMaterials.LEATHER.m_7344_();
   }
}
