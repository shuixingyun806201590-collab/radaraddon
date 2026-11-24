package com.verr1.taov.blocks.harbor_shop;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

public class HarborShopOffersV1 {
   public static final Serializer<HarborShopOffersV1> SER = SerializeUtils.of(HarborShopOffersV1::serialize, HarborShopOffersV1::deserialize);
   public ItemStack itemPurchase = ItemStack.f_41583_;
   public ItemStack itemSold = ItemStack.f_41583_;
   public int stock = -1;
   public int emeraldPrice = 0;
   public boolean isCharging = true;
   public boolean customsCheck = false;
   public int requiredLevel = 0;
   public int weight = 0;

   public HarborShopOffersV1() {
   }

   public HarborShopOffersV1(
      ItemStack itemPurchase, ItemStack itemSold, int stock, int emeraldPrice, boolean isCharging, boolean customsCheck, int requiredLevel, int weight
   ) {
      this.itemPurchase = itemPurchase.m_41777_();
      this.itemSold = itemSold.m_41777_();
      this.stock = stock;
      this.emeraldPrice = emeraldPrice;
      this.isCharging = isCharging;
      this.customsCheck = customsCheck;
      this.requiredLevel = requiredLevel;
      this.weight = weight;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("ItemPurchase", this.itemPurchase.m_41739_(new CompoundTag()));
      tag.m_128365_("ItemSold", this.itemSold.m_41739_(new CompoundTag()));
      tag.m_128405_("Stock", this.stock);
      tag.m_128405_("EmeraldPrice", this.emeraldPrice);
      tag.m_128379_("Charging", this.isCharging);
      tag.m_128379_("CustomsCheck", this.customsCheck);
      tag.m_128405_("RequiredLevel", this.requiredLevel);
      tag.m_128405_("Weight", this.weight);
      return tag;
   }

   public static HarborShopOffersV1 deserialize(CompoundTag tag) {
      HarborShopOffersV1 o = new HarborShopOffersV1();
      o.itemPurchase = ItemStack.m_41712_(tag.m_128469_("ItemPurchase"));
      o.itemSold = ItemStack.m_41712_(tag.m_128469_("ItemSold"));
      o.stock = tag.m_128451_("Stock");
      o.emeraldPrice = tag.m_128451_("EmeraldPrice");
      o.isCharging = tag.m_128471_("Charging");
      o.customsCheck = tag.m_128471_("CustomsCheck");
      o.requiredLevel = tag.m_128451_("RequiredLevel");
      o.weight = tag.m_128451_("Weight");
      return o;
   }

   public HarborShopOffersV1 copy() {
      return new HarborShopOffersV1(
         this.itemPurchase.m_41777_(),
         this.itemSold.m_41777_(),
         this.stock,
         this.emeraldPrice,
         this.isCharging,
         this.customsCheck,
         this.requiredLevel,
         this.weight
      );
   }

   @Override
   public String toString() {
      return "HarborShopOffers{itemPurchase="
         + this.itemPurchase
         + ", itemSold="
         + this.itemSold
         + ", stock="
         + this.stock
         + ", emeraldPrice="
         + this.emeraldPrice
         + ", isCharging="
         + this.isCharging
         + ", customsCheck="
         + this.customsCheck
         + ", requiredLevel="
         + this.requiredLevel
         + ", weight="
         + this.weight
         + "}";
   }
}
