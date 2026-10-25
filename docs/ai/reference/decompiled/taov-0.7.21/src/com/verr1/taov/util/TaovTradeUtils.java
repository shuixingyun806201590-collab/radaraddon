package com.verr1.taov.util;

import com.cainiao1053.cbcmoreshells.CBCMSBlocks;
import com.cainiao1053.cbcmoreshells.CBCMSItems;
import com.simibubi.create.AllItems;
import com.simibubi.create.foundation.utility.NBTHelper;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferGroupLoader;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferList;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersGroup;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.index.TaovItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public class TaovTradeUtils {
   public static final double STOCK_PERIOD = 16384.0;
   public static final double SHIPDOCK_PRICE_COEF = 34.0;

   public static double getStockDetentionChance(TaovPlayerStatsData data) {
      double reputationInv = 1.0 - data.reputation;
      if (reputationInv < 0.1) {
         return 0.0;
      } else {
         return reputationInv > 0.3 ? 0.45 : reputationInv * 0.8;
      }
   }

   public static List<ItemStack> registryNameToStacks(String registryName, int count) {
      List<ItemStack> stacks = new ArrayList<>();
      if (count <= 0) {
         return stacks;
      } else {
         ResourceLocation id = ResourceLocation.m_135820_(registryName);
         if (id == null) {
            return stacks;
         } else {
            Item item = (Item)BuiltInRegistries.f_257033_.m_7745_(id);
            if (item == Items.f_41852_) {
               return stacks;
            } else {
               int maxStackSize = item.m_41459_();

               while (count > 0) {
                  int n = Math.min(count, maxStackSize);
                  stacks.add(new ItemStack(item, n));
                  count -= n;
               }

               return stacks;
            }
         }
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

   public static List<HarborShopOffersV1> setOfferPriceChange(List<HarborShopOffersV1> offers, double priceCoef) {
      offers.forEach(offer -> offer.emeraldPrice = (int)((double)offer.emeraldPrice * priceCoef));
      return offers;
   }

   public static List<HarborShopOffersV1> randomizeOfferStock(List<HarborShopOffersV1> offers, double stockWave, double priceCoef) {
      offers.forEach(offer -> {
         offer.emeraldPrice = (int)((double)offer.emeraldPrice * priceCoef);
         offer.stock = (int)Math.max(Math.round((double)offer.stock * (stockWave * 2.0 * Math.random() + 1.0 - stockWave)), 1L);
      });
      return offers;
   }

   public static double getPriceCoef(ServerLevel level) {
      TaovWorldStatsData worldData = TaovWorldStatsStorage.get(level).getOrCreate(0L);
      return getPriceCoef(worldData.worldPeriodicalProperties.tradeProsperity);
   }

   public static double getPriceCoef(double tradePros) {
      return 1.0 / (1.0 + (tradePros - 1.0) / 1.25);
   }

   public static List<HarborShopOffersV1> addOfferListFromGroup(HarborShopOffersGroup group, double priceCoef) {
      List<HarborShopOffersV1> list = HarborShopOfferList.get(group.name);
      if (list.isEmpty()) {
         return List.of();
      } else {
         if (group.numberOfOffers < 0 || list.size() < group.numberOfOffers) {
            group.numberOfOffers = list.size();
         }

         List<HarborShopOffersV1> copied = list.stream().map(HarborShopOffersV1::copy).toList();
         return TaovMathUtils.weightedSampleUnique(randomizeOfferStock(copied, group.stockWave, priceCoef), group.numberOfOffers);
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

   public static HarborShopOffersV1 addShipdockOffer(IslandShipdockUnit shipdock, double priceModifier) {
      HarborShopOffersV1 offer = new HarborShopOffersV1();
      ItemStack blueprint = shipdockToBlueprint(shipdock);
      offer.itemSold = blueprint;
      offer.stock = 1;
      offer.isCharging = true;
      offer.emeraldPrice = (int)((double)shipdock.cost * 34.0 * priceModifier);
      offer.requiredLevel = Math.min(shipdock.strengthReference / 46 + 1, 5);
      return offer;
   }

   public static HarborShopOffersV1 addNormalIslandDeliveryOffer(TaovIslandStatsData island, int count) {
      HarborShopOffersV1 offer = new HarborShopOffersV1();
      offer.itemSold = new ItemStack(TaovItems.DELIVERY_STOCK);
      CompoundTag tag = new CompoundTag();
      tag.m_128356_("Destination", island.pos.m_121878_());
      tag.m_128359_("name", island.name);
      tag.m_128359_("second_name", island.second_name);
      offer.itemSold.m_41751_(tag);
      offer.stock = count;
      offer.isCharging = true;
      offer.requiredLevel = 1;
      offer.emeraldPrice = 10;
      return offer;
   }

   public static HarborShopOffersV1 receiveNormalIslandDeliveryOffer() {
      HarborShopOffersV1 offer = new HarborShopOffersV1();
      offer.itemPurchase = new ItemStack(TaovItems.DELIVERY_STOCK);
      offer.stock = 64;
      offer.isCharging = false;
      offer.customsCheck = true;
      offer.requiredLevel = 1;
      offer.emeraldPrice = 25;
      return offer;
   }

   public static List<HarborShopOffersV1> setOfferFriendliness(List<HarborShopOffersV1> offers, boolean allyStock, double requiredFriendliness) {
      for (HarborShopOffersV1 offer : offers) {
         offer.allyStock = allyStock;
         offer.requiredFriendliness = requiredFriendliness;
      }

      return offers;
   }

   public static List<ItemStack> costToIron(int cost) {
      List<ItemStack> irons = new ArrayList<>();
      if (cost <= 0) {
         irons.add(ItemStack.f_41583_);
         return irons;
      } else {
         int items = cost % 9;

         for (int blocks = cost / 9; blocks > 0; blocks -= 64) {
            if (blocks >= 64) {
               irons.add(new ItemStack(Items.f_41913_, 64));
            } else {
               irons.add(new ItemStack(Items.f_41913_, blocks));
            }
         }

         if (items > 0) {
            irons.add(new ItemStack(Items.f_42416_, items));
         }

         return irons;
      }
   }

   public static void sendIronToPlayer(List<ItemStack> irons, ServerPlayer player) {
      irons.stream().<ItemStack>map(ItemStack::m_41777_).forEach(iron -> {
         if (!player.m_36356_(iron)) {
            player.m_36176_(iron, false);
         }
      });
   }

   public static int countIronInPack(Inventory inv) {
      int count = 0;

      for (int i = 0; i < inv.m_6643_(); i++) {
         ItemStack st = inv.m_8020_(i);
         if (st.m_41720_() == Items.f_42416_) {
            count += st.m_41613_();
         }

         if (st.m_41720_() == Items.f_41913_) {
            count += st.m_41613_() * 9;
         }
      }

      return count;
   }

   public static boolean consumeIronInPack(ServerPlayer player, int charge) {
      Inventory inv = player.m_150109_();
      int left = countIronInPack(inv) - charge;
      if (left < 0) {
         return false;
      } else {
         for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack st = inv.m_8020_(i);
            if (st.m_41720_() == Items.f_42416_ || st.m_41720_() == Items.f_41913_) {
               inv.m_6836_(i, ItemStack.f_41583_);
            }
         }

         List<ItemStack> refund = costToIron(left);
         refund.stream().<ItemStack>map(ItemStack::m_41777_).forEach(iron -> {
            if (!player.m_36356_(iron)) {
               player.m_36176_(iron, false);
            }
         });
         return true;
      }
   }

   public static List<ItemStack> costToCoal(int cost) {
      List<ItemStack> coals = new ArrayList<>();
      if (cost <= 0) {
         coals.add(ItemStack.f_41583_);
         return coals;
      } else {
         int items = cost % 9;

         for (int blocks = cost / 9; blocks > 0; blocks -= 64) {
            if (blocks >= 64) {
               coals.add(new ItemStack(Items.f_42200_, 64));
            } else {
               coals.add(new ItemStack(Items.f_42200_, blocks));
            }
         }

         if (items > 0) {
            coals.add(new ItemStack(Items.f_42413_, items));
         }

         return coals;
      }
   }

   public static void sendCoalToPlayer(List<ItemStack> coals, ServerPlayer player) {
      coals.stream().<ItemStack>map(ItemStack::m_41777_).forEach(coal -> {
         if (!player.m_36356_(coal)) {
            player.m_36176_(coal, false);
         }
      });
   }

   public static int countCoalInPack(Inventory inv) {
      int count = 0;

      for (int i = 0; i < inv.m_6643_(); i++) {
         ItemStack st = inv.m_8020_(i);
         if (st.m_41720_() == Items.f_42413_) {
            count += st.m_41613_();
         }

         if (st.m_41720_() == Items.f_42200_) {
            count += st.m_41613_() * 9;
         }
      }

      return count;
   }

   public static boolean consumeCoalInPack(ServerPlayer player, int charge) {
      Inventory inv = player.m_150109_();
      int left = countCoalInPack(inv) - charge;
      if (left < 0) {
         return false;
      } else {
         for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack st = inv.m_8020_(i);
            if (st.m_41720_() == Items.f_42413_ || st.m_41720_() == Items.f_42200_) {
               inv.m_6836_(i, ItemStack.f_41583_);
            }
         }

         List<ItemStack> refund = costToCoal(left);
         refund.stream().<ItemStack>map(ItemStack::m_41777_).forEach(coal -> {
            if (!player.m_36356_(coal)) {
               player.m_36176_(coal, false);
            }
         });
         return true;
      }
   }

   public static List<ItemStack> costToSlateSteel(int cost) {
      List<ItemStack> slateSteels = new ArrayList<>();
      if (cost <= 0) {
         slateSteels.add(ItemStack.f_41583_);
         return slateSteels;
      } else {
         int items = cost % 9;

         for (int blocks = cost / 9; blocks > 0; blocks -= 64) {
            if (blocks >= 64) {
               slateSteels.add(new ItemStack(CBCMSBlocks.SLATE_STEEL_BLOCK, 64));
            } else {
               slateSteels.add(new ItemStack(CBCMSBlocks.SLATE_STEEL_BLOCK, blocks));
            }
         }

         if (items > 0) {
            slateSteels.add(new ItemStack(CBCMSItems.SLATE_STEEL_INGOT, items));
         }

         return slateSteels;
      }
   }

   public static void sendSlateSteelToPlayer(List<ItemStack> slateSteels, ServerPlayer player) {
      slateSteels.stream().<ItemStack>map(ItemStack::m_41777_).forEach(slateSteel -> {
         if (!player.m_36356_(slateSteel)) {
            player.m_36176_(slateSteel, false);
         }
      });
   }

   public static int countSlateSteelInPack(Inventory inv) {
      int count = 0;

      for (int i = 0; i < inv.m_6643_(); i++) {
         ItemStack st = inv.m_8020_(i);
         if (st.m_41720_() == CBCMSItems.SLATE_STEEL_INGOT.get()) {
            count += st.m_41613_();
         }

         if (st.m_41720_() == CBCMSBlocks.SLATE_STEEL_BLOCK.m_5456_()) {
            count += st.m_41613_() * 9;
         }
      }

      return count;
   }

   public static boolean consumeSlateSteelInPack(ServerPlayer player, int charge) {
      Inventory inv = player.m_150109_();
      int left = countSlateSteelInPack(inv) - charge;
      if (left < 0) {
         return false;
      } else {
         for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack st = inv.m_8020_(i);
            if (st.m_41720_() == CBCMSItems.SLATE_STEEL_INGOT.get() || st.m_41720_() == CBCMSBlocks.SLATE_STEEL_BLOCK.m_5456_()) {
               inv.m_6836_(i, ItemStack.f_41583_);
            }
         }

         List<ItemStack> refund = costToSlateSteel(left);
         refund.stream().<ItemStack>map(ItemStack::m_41777_).forEach(slateSteel -> {
            if (!player.m_36356_(slateSteel)) {
               player.m_36176_(slateSteel, false);
            }
         });
         return true;
      }
   }
}
