package com.verr1.taov.items.loot_packet;

import com.verr1.taov.util.TaovLootUtils;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class LootPacketItem extends Item {
   private static final String LOOT_TABLE = "LootTable";

   public LootPacketItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      } else {
         ItemStack stack = player.m_21120_(hand);
         CompoundTag tag = stack.m_41784_();
         if (!tag.m_128441_("LootTable")) {
            return InteractionResultHolder.m_19098_(stack);
         } else {
            String table = tag.m_128461_("LootTable");
            TaovLootUtils.rollIntoPlayerInventory((ServerLevel)level, player, table, true);
            player.m_21120_(hand).m_41774_(1);
            return InteractionResultHolder.m_19090_(player.m_21120_(hand));
         }
      }
   }
}
