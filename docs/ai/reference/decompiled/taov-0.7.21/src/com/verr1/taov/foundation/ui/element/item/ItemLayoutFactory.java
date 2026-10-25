package com.verr1.taov.foundation.ui.element.item;

import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BooleanUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.OptionUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.Vector3dUIField;
import com.verr1.taov.network.packets.item_sync.ItemNetworkKey;
import com.verr1.taov.network.synchronizer.INetworkItem;
import com.verr1.taov.util.TaovClientUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class ItemLayoutFactory {
   public static Vector3dUIField createAsVector3dc(final ItemNetworkKey<Vector3d> key, LabelProvider label, int len) {
      return new Vector3dUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, label, len) {
         protected Vector3d provide() {
            return new Vector3d((Vector3dc)ItemLayoutFactory.readFromItem(key, new Vector3d()));
         }

         protected void consume(Vector3d data) {
            ItemLayoutFactory.writeToItem(data, key);
         }
      };
   }

   public static <T extends Enum<?> & Descriptive<?>> OptionUIField<T> createAsOption(
      final ItemNetworkKey<T> key, LabelProvider label, Class<T> clazz, final T defaultValue
   ) {
      return new OptionUIField<T>(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, clazz, label) {
         protected T provide() {
            return ItemLayoutFactory.readFromItem(key, defaultValue);
         }

         protected void consume(T data) {
            ItemLayoutFactory.writeToItem(data, key);
         }
      };
   }

   public static DoubleUIField createAsDouble(final ItemNetworkKey<Double> key, LabelProvider label) {
      return new DoubleUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, label) {
         protected Double provide() {
            return ItemLayoutFactory.readFromItem(key, 0.0);
         }

         protected void consume(Double data) {
            ItemLayoutFactory.writeToItem(data, key);
         }
      };
   }

   public static BooleanUIField createAsBoolean(final ItemNetworkKey<Boolean> key, LabelProvider label) {
      return new BooleanUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, label) {
         protected Boolean provide() {
            return ItemLayoutFactory.readFromItem(key, false);
         }

         protected void consume(Boolean data) {
            ItemLayoutFactory.writeToItem(data, key);
         }
      };
   }

   public static <T> void writeToItem(T value, ItemNetworkKey<T> key) {
      Player p = TaovClientUtils.player();
      if (p != null) {
         ItemStack stack = p.m_21120_(InteractionHand.MAIN_HAND);
         if (stack.m_41720_() instanceof INetworkItem networkItem) {
            networkItem.set(stack, key, value);
         }
      }
   }

   public static <T> T readFromItem(ItemNetworkKey<T> key, T defaultValue) {
      Player p = TaovClientUtils.player();
      if (p == null) {
         return defaultValue;
      } else {
         ItemStack stack = p.m_21120_(InteractionHand.MAIN_HAND);
         return stack.m_41720_() instanceof INetworkItem networkItem ? networkItem.get(stack, key) : defaultValue;
      }
   }
}
