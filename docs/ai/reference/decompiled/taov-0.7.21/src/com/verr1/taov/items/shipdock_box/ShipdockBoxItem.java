package com.verr1.taov.items.shipdock_box;

import com.verr1.taov.Config;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class ShipdockBoxItem extends Item {
   public static final String K_NAMESPACE = "namespace";
   public static final String K_NAME = "name";
   public static final String K_TYPE = "type";
   public static final String K_PROFESSION = "profession";
   public static final String K_STRENGTH = "strength";
   public static final String K_DISTANCE = "distance";

   public ShipdockBoxItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      CompoundTag tag = stack.m_41783_();
      if (tag != null && tag.m_128441_("namespace") && tag.m_128441_("name")) {
         tooltip.add(
            Component.m_237110_(
               "item.shipdock_box.tooltip", new Object[]{Component.m_237115_("ship." + tag.m_128461_("namespace") + "." + tag.m_128461_("name"))}
            )
         );
      }
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(stack);
      } else {
         ServerPlayer serverPlayer = (ServerPlayer)player;
         String playerKey = TaovTeamUtils.getPlayerDataKey(serverPlayer);
         TaovTeamShipdockStorage storage = TaovTeamShipdockStorage.get(serverPlayer.m_284548_());
         TaovTeamShipdockData shipdock = storage.getOrCreate(playerKey);
         if (shipdock.reserved.size() + shipdock.deployed.size() > (Integer)Config.MAX_TEAM_SHIPDOCK.get()) {
         }

         CompoundTag tag = stack.m_41783_();
         if (tag == null || !tag.m_128441_("namespace") || !tag.m_128441_("name")) {
            return InteractionResultHolder.m_19100_(stack);
         } else if (player.m_5647_() == null) {
            player.m_213846_(Component.m_237115_("item.taov_core.shipdock_box.no_team"));
            return InteractionResultHolder.m_19100_(stack);
         } else {
            AIVehicleUnit vehicle = new AIVehicleUnit(
               tag.m_128461_("namespace"),
               tag.m_128461_("name"),
               tag.m_128461_("type").isEmpty() ? "taov_core:ship" : tag.m_128461_("type"),
               tag.m_128451_("strength") == 0 ? 70 : tag.m_128451_("strength"),
               tag.m_128461_("profession").isEmpty() ? "taov_core:normal" : tag.m_128461_("profession"),
               1,
               tag.m_128451_("distance")
            );
            player.m_213846_(
               Component.m_237110_("item.taov_core.shipdock_box.success", new Object[]{Component.m_237115_("ship." + vehicle.namespace + "." + vehicle.name)})
            );
            shipdock.reserved.add(vehicle);
            storage.m_77762_();
            stack.m_41774_(1);
            return InteractionResultHolder.m_19090_(player.m_21120_(hand));
         }
      }
   }
}
