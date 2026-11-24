package com.verr1.taov.util;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.extensions.IForgeItemStack;
import org.joml.Vector2i;

public class TaovSerializers {
   public static Serializer<Vector2i> VECTOR_2I = SerializeUtils.of(v -> {
      CompoundTag tag = new CompoundTag();
      tag.m_128405_("x", v.x());
      tag.m_128405_("y", v.y());
      return tag;
   }, tag -> new Vector2i(tag.m_128451_("x"), tag.m_128451_("y")));
   public static Serializer<List<HarborShopOffersV1>> SHOP_OFFER = SerializeUtils.of(offers -> {
      CompoundTag root = new CompoundTag();
      ListTag arr = new ListTag();

      for (HarborShopOffersV1 o : offers) {
         CompoundTag offerTag = o.serialize();
         arr.add(offerTag);
      }

      root.m_128365_("Offers", arr);
      return root;
   }, root -> {
      List<HarborShopOffersV1> out = new ArrayList<>();
      if (!root.m_128425_("Offers", 9)) {
         return out;
      } else {
         ListTag arr = root.m_128437_("Offers", 10);

         for (int i = 0; i < arr.size(); i++) {
            CompoundTag offerTag = arr.m_128728_(i);
            HarborShopOffersV1 offer = HarborShopOffersV1.deserialize(offerTag);
            out.add(offer);
         }

         return out;
      }
   });
   public static Serializer<UUID> UUID = SerializeUtils.of(u -> {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("uuid", u.toString());
      return tag;
   }, tag -> java.util.UUID.fromString(tag.m_128461_("uuid")));
   public static Serializer<ItemStack> ITEM_STACK = SerializeUtils.of(IForgeItemStack::serializeNBT, ItemStack::m_41712_);
}
