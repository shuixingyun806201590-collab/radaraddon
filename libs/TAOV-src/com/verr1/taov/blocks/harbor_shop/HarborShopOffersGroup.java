package com.verr1.taov.blocks.harbor_shop;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class HarborShopOffersGroup {
   public static final Serializer<HarborShopOffersGroup> SER = SerializeUtils.of(HarborShopOffersGroup::serialize, HarborShopOffersGroup::deserialize);
   public String name;
   public double stockWave;
   public double priceWave;
   public int numberOfOffers;

   public HarborShopOffersGroup() {
   }

   public HarborShopOffersGroup(String name, double stockWave, double priceWave, int numberOfOffers) {
      this.name = name;
      this.stockWave = stockWave;
      this.priceWave = priceWave;
      this.numberOfOffers = numberOfOffers;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("name", this.name);
      tag.m_128347_("stockWave", this.stockWave);
      tag.m_128347_("priceWave", this.priceWave);
      tag.m_128405_("numberOfOffers", this.numberOfOffers);
      return tag;
   }

   public static HarborShopOffersGroup deserialize(CompoundTag tag) {
      HarborShopOffersGroup g = new HarborShopOffersGroup();
      g.name = tag.m_128461_("name");
      g.stockWave = tag.m_128459_("stockWave");
      g.priceWave = tag.m_128459_("priceWave");
      g.numberOfOffers = tag.m_128451_("numberOfOffers");
      return g;
   }

   @Override
   public String toString() {
      return "HarborShopOffers{name="
         + this.name
         + ", stockWave="
         + this.stockWave
         + ", priceWave="
         + this.priceWave
         + ", numberOfOffers="
         + this.numberOfOffers
         + "}";
   }
}
