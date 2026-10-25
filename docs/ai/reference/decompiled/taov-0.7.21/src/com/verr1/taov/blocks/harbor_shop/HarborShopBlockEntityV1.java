package com.verr1.taov.blocks.harbor_shop;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTradeInfoStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.items.TradeStockItem;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovTeamUtils;
import com.verr1.taov.util.TaovTradeUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class HarborShopBlockEntityV1 extends TaovBlockEntityBase {
   public static final Serializer<List<HarborShopOffersV1>> OFFERS_SER = SerializeUtils.ofList(HarborShopOffersV1.SER);
   public static final Serializer<List<HarborShopOffersGroup>> GROUP_SER = SerializeUtils.ofList(HarborShopOffersGroup.SER);
   private final List<HarborShopOffersV1> offers = new ArrayList<>();
   private final List<HarborShopOffersGroup> groups = new ArrayList<>();
   private int identifier = -1;
   private boolean hasStockOffers = false;

   public HarborShopBlockEntityV1(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.groups.add(new HarborShopOffersGroup("taov_core:harbor_common", 0.1, 0.1, -1));
      this.registerInt(this::identifier, this::setIdentifier, TaovNetKeys.IDENTIFIER);
      this.registerSynchronizable(this::getAllOffers, this::setAllOffers, OFFERS_SER, TaovNetKeys.SHOP_OFFER);
      this.registerBoolean(this::hasStockOffers, this::setHasStockOffers, TaovNetKeys.HAS_STOCK_OFFERS);
      this.registerSynchronizable(this::getAllOffersGroup, this::setAllOffersGroup, GROUP_SER, TaovNetKeys.SHOP_GROUP);
   }

   public List<HarborShopOffersV1> getOffers() {
      return this.offers;
   }

   public boolean buy(ServerPlayer player, int serverIndex) {
      HarborShopOffersV1 o = this.offers.get(serverIndex);
      if (o.itemSold.m_41619_() && o.itemPurchase.m_41619_()) {
         return false;
      } else if (o.stock == 0) {
         return false;
      } else {
         TaovPlayerStatsStorage playerStats = TaovPlayerStatsStorage.get(player.m_284548_());
         TaovPlayerStatsData playerData = playerStats.getOrCreate(TaovTeamUtils.getPlayerDataKey(player));
         if (playerData.playerLevel < o.requiredLevel) {
            return false;
         } else {
            Inventory inv = player.m_150109_();
            boolean legal = true;
            int needed = 0;
            int have = 0;
            if (!o.itemPurchase.m_41619_()) {
               needed = o.itemPurchase.m_41613_();

               for (int i = 0; i < inv.m_6643_(); i++) {
                  ItemStack st = inv.m_8020_(i);
                  if (!st.m_41619_() && ItemStack.m_41656_(st, o.itemPurchase)) {
                     have += st.m_41613_();
                     if (st.m_41720_() instanceof TradeStockItem && !customsCheck(st, this.m_58899_(), player)) {
                        legal = false;
                     }
                  }

                  if (have >= needed) {
                     break;
                  }
               }

               if (have < needed) {
                  return false;
               }
            }

            int price = o.emeraldPrice;
            if (o.isCharging && !TaovTradeUtils.consumeEmeraldsInPack(player, price)) {
               return false;
            } else {
               if (!o.isCharging) {
                  if (o.customsCheck) {
                     if (!legal) {
                        price = (int)((double)price * 0.9);
                     }

                     double reputation = playerData.reputation;
                     price = (int)((double)price * TaovMathUtils.reputationToPriceModifier(reputation));
                  }

                  if (price > 0) {
                     if (Math.random() < TaovTradeUtils.getStockDetentionChance(playerData)) {
                        player.m_213846_(Component.m_237115_("message.taov_core.harbor_shop.stock_seized"));
                     } else {
                        TaovTradeUtils.sendEmeraldToPlayer(TaovTradeUtils.priceToEmerald(price), player);
                     }
                  }
               }

               if (!o.itemPurchase.m_41619_()) {
                  int remain = needed;

                  for (int i = 0; i < inv.m_6643_(); i++) {
                     ItemStack stx = inv.m_8020_(i);
                     if (!stx.m_41619_() && ItemStack.m_41656_(stx, o.itemPurchase)) {
                        int take = Math.min(remain, stx.m_41613_());
                        stx.m_41774_(take);
                        remain -= take;
                        if (remain <= 0) {
                           break;
                        }
                     }
                  }
               }

               if (!o.itemSold.m_41619_()) {
                  ItemStack toGive = o.itemSold.m_41777_();
                  if (toGive.m_41720_() instanceof TradeStockItem) {
                     CompoundTag tag = o.itemSold.m_41784_();
                     tag.m_128356_("TradePos", this.m_58899_().m_121878_());
                     tag.m_128405_("PurchasePrice", price);
                     tag.m_128356_("TradeTime", this.level().m_46467_());
                     toGive.m_41751_(tag);
                  }

                  if (!player.m_36356_(toGive)) {
                     player.m_36176_(toGive, false);
                  }
               }

               if (o.stock > 0) {
                  o.stock--;
               }

               if (o.customsCheck && !legal) {
                  player.m_213846_(Component.m_237115_("message.taov_core.harbor_shop.illegal_trade"));
                  playerStats.reduceReputation(TaovTeamUtils.getPlayerDataKey(player), 0.005 * Math.random());
                  playerStats.m_77762_();
                  if (Math.random() < 0.075) {
                     List<AIVehicleUnit> poolRaw = AIVehicleUnitList.get("taov_core:raids");
                     int maxStrength = getMaximumRaidStrength(playerData);
                     int raidCounts = 1;
                     int actualMaxStrength = maxStrength / raidCounts;
                     List<AIVehicleUnit> pool = TaovAISpawningUtils.filterVehiclesFromStrength(poolRaw, maxStrength / 3, actualMaxStrength);
                     BlockPos selfPos = this.m_58899_();

                     for (int ix = 0; ix < raidCounts; ix++) {
                        int spawnRange = (int)(200.0 / playerData.reputation);
                        Vec3 spawnPos = TaovAISpawningUtils.findGenerationPoint(
                           new Vec3((double)selfPos.m_123341_(), (double)selfPos.m_123342_(), (double)selfPos.m_123343_()),
                           (double)selfPos.m_123342_(),
                           spawnRange
                        );
                        AIVehicleUnit vehicle;
                        if (!TaovAISpawningUtils.checkInBiome(
                           BiomeTags.f_207603_, new BlockPos((int)spawnPos.f_82479_, (int)spawnPos.f_82480_, (int)spawnPos.f_82481_), this.level()
                        )) {
                           List<AIVehicleUnit> actualPool = TaovAISpawningUtils.filterVehiclesFromType(pool, "taov_core:aircraft");
                           vehicle = TaovAISpawningUtils.selectVehicleFromPool(actualPool);
                        } else {
                           List<AIVehicleUnit> actualPool = TaovAISpawningUtils.filterVehiclesFromType(pool, "taov_core:ship");
                           vehicle = TaovAISpawningUtils.selectVehicleFromPool(actualPool);
                        }

                        if (vehicle != null) {
                           AISpawnResult result = TaovAISpawningUtils.spawnVehicleFromUnit(vehicle, spawnPos, this.level());
                           TaovAISpawningUtils.notifyPlayersAroundCustomize(
                              spawnPos, this.level(), spawnRange, Component.m_237115_("taov_core.message.ship_generate_illegal_trade")
                           );
                           TaovMod.LOGGER.info("Spawned Raid");
                        }
                     }
                  }
               } else if (o.customsCheck && playerData.reputation < 1.0) {
                  playerStats.addReputation(TaovTeamUtils.getPlayerDataKey(player), 0.001 * Math.random());
                  playerStats.m_77762_();
               }

               this.m_6596_();
               return true;
            }
         }
      }
   }

   public static int getMaximumRaidStrength(TaovPlayerStatsData stats) {
      double reputation = stats.reputation;
      double playerLevel = (double)stats.playerLevel;
      int maxStrength = 200;
      if (reputation > 1.0) {
         maxStrength = (int)(25.0 * (playerLevel / 5.0 + 1.0) / reputation);
      } else if (reputation > 0.6) {
         maxStrength = (int)(25.0 * (playerLevel / 5.0 + 1.0) / (reputation * reputation));
      }

      return maxStrength;
   }

   public static int getRaidVehicleCounts(TaovPlayerStatsData stats) {
      double reputation = stats.reputation;
      if (reputation > 1.0) {
         return 1;
      } else {
         return reputation > 0.8 ? TaovMathUtils.randIntInclusive(1, 2) : TaovMathUtils.randIntInclusive(1, 3);
      }
   }

   public boolean checkLegality(HarborShopOffersV1 o, ServerPlayer player) {
      if (o.itemSold.m_41619_() && o.itemPurchase.m_41619_()) {
         return false;
      } else if (o.stock == 0) {
         return false;
      } else {
         Inventory inv = player.m_150109_();
         if (!o.itemPurchase.m_41619_()) {
            for (int i = 0; i < inv.m_6643_(); i++) {
               ItemStack st = inv.m_8020_(i);
               if (!st.m_41619_()
                  && ItemStack.m_41656_(st, o.itemPurchase)
                  && st.m_41720_() instanceof TradeStockItem
                  && !customsCheck(st, this.m_58899_(), player)) {
                  this.f_58857_.m_5594_(null, this.m_58899_(), SoundEvents.f_11699_, SoundSource.BLOCKS, 2.5F, 0.9F);
                  return false;
               }
            }
         }

         this.f_58857_.m_5594_(null, this.m_58899_(), (SoundEvent)SoundEvents.f_12210_.get(), SoundSource.BLOCKS, 2.5F, 1.0F);
         return true;
      }
   }

   public static boolean customsCheck(ItemStack stack, BlockPos pos, ServerPlayer player) {
      if (!stack.m_41782_()) {
         return false;
      } else {
         CompoundTag tag = stack.m_41783_();
         if (!tag.m_128441_("TradePos")) {
            return false;
         } else if (!tag.m_128441_("FromHarbor")) {
            return false;
         } else if (!tag.m_128441_("ToHarbor")) {
            return false;
         } else if (!tag.m_128441_("FromShip")) {
            return false;
         } else {
            BlockPos tradePos = BlockPos.m_122022_(tag.m_128454_("TradePos"));
            BlockPos departHarborPos = BlockPos.m_122022_(tag.m_128454_("FromHarbor"));
            BlockPos arrivalHarborPos = BlockPos.m_122022_(tag.m_128454_("ToHarbor"));
            if (departHarborPos.m_123333_(arrivalHarborPos) < 512) {
               player.m_213846_(Component.m_237115_("message.taov_core.harbor_shop.illegal_trade.close_trade"));
               return false;
            } else if (tradePos.m_123333_(departHarborPos) > 384) {
               player.m_213846_(Component.m_237115_("message.taov_core.harbor_shop.illegal_trade.incorrect_departure"));
               return false;
            } else if (arrivalHarborPos.m_123333_(pos) > 384) {
               player.m_213846_(Component.m_237115_("message.taov_core.harbor_shop.illegal_trade.incorrect_arrival"));
               return false;
            } else {
               if (stack.m_41720_() instanceof TradeStockItem ts) {
                  if (!tag.m_128441_("TradeTime")) {
                     return false;
                  }

                  long time = player.m_9236_().m_46467_() - tag.m_128454_("TradeTime");
                  int timeLeft = ts.getMaxTime() - (int)time;
                  if (timeLeft <= 0) {
                     player.m_213846_(Component.m_237115_("message.taov_core.harbor_shop.illegal_trade.expire"));
                     return false;
                  }
               }

               return true;
            }
         }
      }
   }

   @Override
   public void lazyTickServer() {
      this.syncForAllPlayers(true, new NetworkKey[]{TaovNetKeys.SHOP_OFFER});
   }

   public List<HarborShopOffersV1> getAllOffers() {
      return this.offers;
   }

   public void setAllOffers(List<HarborShopOffersV1> offers) {
      this.offers.clear();
      this.offers.addAll(offers);
   }

   public List<HarborShopOffersGroup> getAllOffersGroup() {
      return this.groups;
   }

   public void setAllOffersGroup(List<HarborShopOffersGroup> group) {
      this.groups.clear();
      this.groups.addAll(group);
   }

   public HarborShopOffeTransfer getAvailableOffers(TaovPlayerStatsData playerData) {
      List<HarborShopOffersV1> availableOffers = new ArrayList<>();
      List<Integer> index = new ArrayList<>();
      int playerLevel = playerData.playerLevel;
      this.offers.forEach(offer -> {
         if (playerLevel >= offer.requiredLevel) {
            availableOffers.add(offer);
            index.add(this.offers.indexOf(offer));
         }
      });
      return new HarborShopOffeTransfer(availableOffers, index);
   }

   public void refreshOffers() {
      TaovTradeInfoStorage tradeInfo = TaovTradeInfoStorage.get(this.level());
      if (tradeInfo.getIdentifier() != this.identifier) {
         this.identifier = tradeInfo.getIdentifier();
         this.offers.clear();
         BlockPos pos = this.m_58899_();
         if (this.hasStockOffers) {
            TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(this.level());
            TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
            this.addStockTrade(pos, new ItemStack(TaovItems.WINE_TRADE_STOCK, 1), tradeInfo, worldData, 40.0, 75, 1, 0.95);
            this.addStockTrade(pos, new ItemStack(TaovItems.TEA_TRADE_STOCK, 1), tradeInfo, worldData, 31.0, 65, 1, 0.95);
            this.addStockTrade(pos, new ItemStack(TaovItems.COFFEE_TRADE_STOCK, 1), tradeInfo, worldData, 49.0, 95, 2, 0.95);
            this.addStockTrade(pos, new ItemStack(TaovItems.PICKLED_SNIFFER_EGG_TRADE_STOCK, 1), tradeInfo, worldData, 53.0, 102, 2, 0.95);
            this.addStockTrade(pos, new ItemStack(TaovItems.JADE_TRADE_STOCK, 1), tradeInfo, worldData, 67.0, 120, 3, 0.95);
            this.addStockTrade(pos, new ItemStack(TaovItems.JEWELRY_TRADE_STOCK, 1), tradeInfo, worldData, 73.0, 130, 3, 0.95);
            this.addStockTrade(pos, new ItemStack(TaovItems.MEDICINE_TRADE_STOCK, 1), tradeInfo, worldData, 85.0, 102, 3, 0.95);
         }

         this.groups.forEach(group -> this.offers.addAll(TaovTradeUtils.addOfferListFromGroup(group, TaovTradeUtils.getPriceCoef(this.level()))));
         this.m_6596_();
      }
   }

   public void addOfferList(String group, double stockWave, double priceWave, int number) {
      List<HarborShopOffersV1> list = HarborShopOfferList.get(group);
      if (!list.isEmpty()) {
         if (number < 0 || list.size() < number) {
            number = list.size();
         }

         List<HarborShopOffersV1> copied = list.stream().map(HarborShopOffersV1::copy).toList();
         this.offers.addAll(TaovMathUtils.weightedSampleUnique(randomizeOffers(copied, stockWave, priceWave), number));
      }
   }

   public static List<HarborShopOffersV1> randomizeOffers(List<HarborShopOffersV1> offers, double stockWave, double priceWave) {
      offers.forEach(offer -> {
         offer.emeraldPrice = (int)((double)offer.emeraldPrice * (priceWave * 2.0 * Math.random() + 1.0 - priceWave));
         offer.stock = (int)Math.max(Math.round((double)offer.stock * (stockWave * 2.0 * Math.random() + 1.0 - stockWave)), 1L);
      });
      return offers;
   }

   public void addStockTrade(
      BlockPos pos,
      ItemStack stack,
      TaovTradeInfoStorage tradeInfo,
      TaovWorldStatsData worldData,
      double amp,
      int basePrice,
      int requiredLevel,
      double purchaseReduction
   ) {
      double amplifiedAmp = amp * worldData.stockAmplitudeModifier;
      double period = 16384.0;
      int price = TaovMathUtils.getCurrentStockPrice(
         pos, this.level(), amplifiedAmp, amplifiedAmp, amplifiedAmp, period, stack.m_41720_(), tradeInfo, basePrice
      );
      this.offers.add(new HarborShopOffersV1(ItemStack.f_41583_, stack, TaovMathUtils.randIntInclusive(18, 54), price, true, false, requiredLevel, 1));
      this.offers.add(new HarborShopOffersV1(stack, ItemStack.f_41583_, 54, (int)((double)price * purchaseReduction), false, true, requiredLevel, 1));
   }

   public int identifier() {
      return this.identifier;
   }

   public void setIdentifier(int identifier) {
      this.identifier = identifier;
   }

   public boolean hasStockOffers() {
      return this.hasStockOffers;
   }

   public void setHasStockOffers(boolean hasStockOffers) {
      this.hasStockOffers = hasStockOffers;
   }
}
