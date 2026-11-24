package com.verr1.taov.util;

import com.simibubi.create.AllItems;
import com.simibubi.create.foundation.utility.NBTHelper;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferGroupLoader;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferList;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersGroup;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.index.TaovItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public class TaovTradeUtils {
   public static final double STOCK_PERIOD = 16384.0;
   public static final double SHIPDOCK_PRICE_COEF = 25.5;

   public static double getStockDetentionChance(TaovPlayerStatsData data) {
      double reputationInv = 1.0 - data.reputation;
      if (reputationInv < 0.1) {
         return 0.0;
      } else {
         return reputationInv > 0.3 ? 0.45 : reputationInv * 0.8;
      }
   }

   public static List<ItemStack> priceToEmerald(int price) {
      List<ItemStack> emeralds = new ArrayList<>();
      if (price <= 0) {
         emeralds.add(ItemStack.f_41583_);
         return emeralds;
      } else {
         int items = price % 9;

         for (int blocks = price / 9; blocks > 0; blocks -= 64) {
            if (blocks >= 64) {
               emeralds.add(new ItemStack(TaovItems.EMERALD_CHEQUE_STACK, 64));
            } else {
               emeralds.add(new ItemStack(TaovItems.EMERALD_CHEQUE_STACK, blocks));
            }
         }

         emeralds.add(new ItemStack(TaovItems.EMERALD_CHEQUE, items));
         return emeralds;
      }
   }

   public static void sendEmeraldToPlayer(List<ItemStack> emeralds, ServerPlayer player) {
      emeralds.stream().<ItemStack>map(ItemStack::m_41777_).forEach(emerald -> {
         if (!player.m_36356_(emerald)) {
            player.m_36176_(emerald, false);
         }
      });
   }

   public static int countEmeraldsInPack(Inventory inv) {
      int count = 0;

      for (int i = 0; i < inv.m_6643_(); i++) {
         ItemStack st = inv.m_8020_(i);
         if (st.m_41720_() == TaovItems.EMERALD_CHEQUE.m_5456_()) {
            count += st.m_41613_();
         }

         if (st.m_41720_() == TaovItems.EMERALD_CHEQUE_STACK.m_5456_()) {
            count += st.m_41613_() * 9;
         }
      }

      return count;
   }

   public static boolean consumeEmeraldsInPack(ServerPlayer player, int charge) {
      Inventory inv = player.m_150109_();
      int left = countEmeraldsInPack(inv) - charge;
      if (left < 0) {
         return false;
      } else {
         for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack st = inv.m_8020_(i);
            if (st.m_41720_() == TaovItems.EMERALD_CHEQUE.m_5456_() || st.m_41720_() == TaovItems.EMERALD_CHEQUE_STACK.m_5456_()) {
               inv.m_6836_(i, ItemStack.f_41583_);
            }
         }

         List<ItemStack> refund = priceToEmerald(left);
         refund.stream().<ItemStack>map(ItemStack::m_41777_).forEach(emerald -> {
            if (!player.m_36356_(emerald)) {
               player.m_36176_(emerald, false);
            }
         });
         return true;
      }
   }

   public static List<HarborShopOffersV1> randomizeOffers(List<HarborShopOffersV1> offers, double stockWave, double priceWave) {
      offers.forEach(offer -> {
         offer.emeraldPrice = (int)((double)offer.emeraldPrice * (priceWave * 2.0 * Math.random() + 1.0 - priceWave));
         offer.stock = (int)Math.max(Math.round((double)offer.stock * (stockWave * 2.0 * Math.random() + 1.0 - stockWave)), 1L);
      });
      return offers;
   }

   public static List<HarborShopOffersV1> addOfferListFromGroup(HarborShopOffersGroup group) {
      List<HarborShopOffersV1> list = HarborShopOfferList.get(group.name);
      if (list.isEmpty()) {
         return List.of();
      } else {
         if (group.numberOfOffers < 0 || list.size() < group.numberOfOffers) {
            group.numberOfOffers = list.size();
         }

         List<HarborShopOffersV1> copied = list.stream().map(HarborShopOffersV1::copy).toList();
         return TaovMathUtils.weightedSampleUnique(randomizeOffers(copied, group.stockWave, group.priceWave), group.numberOfOffers);
      }
   }

   public static List<HarborShopOffersGroup> rollOfferGroups(String key, int number) {
      List<HarborShopOffersGroup> groups = HarborShopOfferGroupLoader.INSTANCE.get(key);
      return TaovMathUtils.sampleWithoutReplacement(groups, number);
   }

   public static ItemStack shipdockToBlueprint(IslandShipdockUnit shipdock) {
      ItemStack blueprint = new ItemStack(AllItems.SCHEMATIC);
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("File", "shipdock/" + shipdock.name + ".nbt");
      tag.m_128359_("VehicleName", shipdock.name);
      tag.m_128359_("Owner", "TAOV2");
      tag.m_128405_("HideFlags", 32);
      tag.m_128405_("Reward", 1);
      tag.m_128365_("Anchor", net.minecraft.nbt.NbtUtils.m_129224_(BlockPos.f_121853_));
      tag.m_128359_("Rotation", Rotation.NONE.name());
      tag.m_128359_("Mirror", Mirror.NONE.name());
      tag.m_128379_("Deployed", false);
      tag.m_128365_("Bounds", NBTHelper.writeVec3i(new Vec3i(40, 20, 40)));
      blueprint.m_41751_(tag);
      blueprint.m_41714_(TaovNameUtils.getPremadeShipTooltip(shipdock));
      return blueprint;
   }

   public static HarborShopOffersV1 addShipdockOffer(IslandShipdockUnit shipdock) {
      HarborShopOffersV1 offer = new HarborShopOffersV1();
      ItemStack blueprint = shipdockToBlueprint(shipdock);
      offer.itemSold = blueprint;
      offer.stock = 1;
      offer.isCharging = true;
      offer.emeraldPrice = (int)((double)shipdock.cost * 25.5);
      offer.requiredLevel = Math.min(shipdock.strengthReference / 46 + 1, 5);
      return offer;
   }
}
