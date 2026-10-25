package com.verr1.taov.blocks.island_buildings.trade_center;

import com.simibubi.create.content.schematics.SchematicItem;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.TaovIslandBuildingBase;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffeTransfer;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferList;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovMissionStorage;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.IndustryType;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.index.TaovStats;
import com.verr1.taov.items.IslandTradeStockItem;
import com.verr1.taov.items.TradeStockItem;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.items.stock_item.DeliveryStockItem;
import com.verr1.taov.items.stock_item.TimedTradeStockItem;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovTeamStatsUtils;
import com.verr1.taov.util.TaovTeamUtils;
import com.verr1.taov.util.TaovTradeUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class TradeCenterBlockEntity extends TaovIslandBuildingBase {
   public static final Serializer<List<HarborShopOffersV1>> OFFERS_SER = SerializeUtils.ofList(HarborShopOffersV1.SER);
   private final List<HarborShopOffersV1> offers = new ArrayList<>();
   private int days = -1;

   public TradeCenterBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::getDays, this::setDays, TaovNetKeys.DAYS);
      this.registerSynchronizable(this::getAllOffers, this::setAllOffers, OFFERS_SER, TaovNetKeys.SHOP_OFFER);
   }

   public List<HarborShopOffersV1> getOffers() {
      return this.offers;
   }

   public boolean buy(ServerPlayer player, int serverIndex, int tradeAmount, FactionPreference preference) {
      HarborShopOffersV1 o = this.offers.get(serverIndex);
      if (o.itemSold.m_41619_() && o.itemPurchase.m_41619_()) {
         return false;
      } else if (o.stock - tradeAmount < 0) {
         return false;
      } else {
         TaovPlayerStatsStorage playerStats = TaovPlayerStatsStorage.get(player.m_284548_());
         String teamKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovPlayerStatsData playerData = playerStats.getOrCreate(teamKey);
         WorldPeriodicalProperties worldProperties = TaovWorldStatsStorage.get((ServerLevel)this.f_58857_).getOrCreate(0L).worldPeriodicalProperties;
         if (playerData.playerLevel < o.requiredLevel) {
            return false;
         } else {
            Optional<TaovIslandStatsData> islandData = TaovIslandUtils.getIslandAt(this.level(), this.m_58899_());
            if (islandData.isEmpty()) {
               return false;
            } else {
               TaovFactionData faction = TaovFactionStorage.get(this.level()).get(islandData.get().faction);
               if (faction == null) {
                  return false;
               } else {
                  Inventory inv = player.m_150109_();
                  boolean legal = true;
                  int needed = 0;
                  int have = 0;
                  if (!o.itemPurchase.m_41619_()) {
                     needed = o.itemPurchase.m_41613_() * tradeAmount;

                     for (int i = 0; i < inv.m_6643_(); i++) {
                        ItemStack st = inv.m_8020_(i);
                        if (!st.m_41619_() && ItemStack.m_41656_(st, o.itemPurchase)) {
                           have += st.m_41613_();
                           if (st.m_41720_() instanceof TradeStockItem) {
                              if (!customsCheck(st, this.m_58899_(), player)) {
                                 legal = false;
                              }

                              if (!correctDelivery(st, this.m_58899_(), player)) {
                                 return false;
                              }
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

                  int price = o.emeraldPrice * tradeAmount;
                  if (o.isCharging && !TaovTradeUtils.consumeEmeraldsInPack(player, price)) {
                     return false;
                  } else {
                     if (!o.isCharging) {
                        if (o.customsCheck) {
                           price = (int)((double)price * preference.salesPriceModifier());
                           if (!legal) {
                              price = (int)((double)price * 0.9);
                           } else if (o.itemPurchase.m_41720_() instanceof TradeStockItem) {
                              TaovMissionStorage missionStorage = TaovMissionStorage.get(this.level());
                              TaovMissionData missionData = missionStorage.getOrCreate(TaovTeamUtils.getPlayerDataKey(player));
                              boolean handled = false;

                              for (TaovMissionUnit unit : missionData.missions) {
                                 for (AbstractMissionTask task : unit.tasks) {
                                    if (task.addProgress(o.itemPurchase, tradeAmount, islandData.get().pos.m_121878_(), true)) {
                                       handled = true;
                                       break;
                                    }
                                 }

                                 if (handled) {
                                    missionStorage.m_77762_();
                                    break;
                                 }
                              }

                              TaovTeamStatsUtils.addStatCount(player, (ResourceLocation)TaovStats.TRADE_STOCK.get(), tradeAmount);
                              TaovAdvancements.ISLAND_TRADE_SELL.award(player);
                           }

                           double reputation = playerData.reputation;
                           price = (int)((double)price * TaovMathUtils.reputationToPriceModifier(reputation));
                        }

                        if (price > 0) {
                           TaovTradeUtils.sendEmeraldToPlayer(TaovTradeUtils.priceToEmerald(price), player);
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
                           tag.m_128405_("PurchasePrice", price / tradeAmount);
                           tag.m_128356_("TradeTime", this.level().m_46467_());
                           toGive.m_41751_(tag);
                           TaovAdvancements.ISLAND_TRADE_BUY.award(player);
                        }

                        for (int ix = 0; ix < tradeAmount; ix++) {
                           if (!player.m_36356_(toGive.m_41777_())) {
                              player.m_36176_(toGive.m_41777_(), false);
                           }
                        }

                        if (o.itemSold.m_41720_() instanceof SchematicItem && o.itemSold.m_41782_() && o.itemSold.m_41783_().m_128441_("VehicleName")) {
                           String name = o.itemSold.m_41783_().m_128461_("VehicleName");
                           List<BuildingData> buildings = TaovIslandUtils.collectBuildings(islandData.get());
                           List<HarborBuildingData> harbors = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.HARBOR);
                           boolean shouldRemove = false;

                           for (HarborBuildingData harbor : harbors) {
                              int removeIndex = 0;

                              for (IslandShipdockUnit ship : harbor.harbor) {
                                 if (ship.name.equals(name)) {
                                    shouldRemove = true;
                                    break;
                                 }

                                 removeIndex++;
                              }

                              if (shouldRemove) {
                                 harbor.harbor.remove(removeIndex);
                                 faction.factionProperties.vault = faction.factionProperties.vault + o.emeraldPrice;
                                 break;
                              }
                           }
                        }
                     }

                     if (o.stock >= tradeAmount) {
                        o.stock -= tradeAmount;
                     }

                     if (o.customsCheck && !legal) {
                        if (price > 200) {
                           TaovWorldStatsStorage.get(this.level()).addNews(NewsEntry.illegalTrade(player, islandData.get(), 0.4), 0.45, 0.2);
                        }

                        player.m_213846_(Component.m_237115_("message.taov_core.harbor_shop.illegal_trade"));
                        playerStats.reduceReputation(TaovTeamUtils.getPlayerDataKey(player), 0.003 * Math.random() * (double)tradeAmount);
                        playerStats.m_77762_();
                     } else if (o.customsCheck && playerData.reputation < 1.5) {
                        playerStats.addReputation(TaovTeamUtils.getPlayerDataKey(player), 0.0015 * Math.random() * (double)tradeAmount);
                        playerStats.m_77762_();
                     }

                     if (o.itemSold.m_41720_() instanceof IslandTradeStockItem itsi) {
                        itsi.applyEffectToIsland(islandData.get(), true, tradeAmount, price);
                        itsi.applyEffectToFaction(faction, true, tradeAmount, price, teamKey);
                     }

                     if (o.itemPurchase.m_41720_() instanceof IslandTradeStockItem itsi) {
                        itsi.applyEffectToIsland(islandData.get(), false, tradeAmount, price);
                        itsi.applyEffectToFaction(faction, false, tradeAmount, price, teamKey);
                     }

                     this.m_6596_();
                     return true;
                  }
               }
            }
         }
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

   public void handleTrade(ServerPlayer player, Map<Integer, Integer> cart, FactionPreference preference) {
      for (Entry<Integer, Integer> entry : cart.entrySet()) {
         this.buy(player, entry.getKey(), entry.getValue(), preference);
      }

      TaovIslandStatsStorage islandStatsStorage = TaovIslandStatsStorage.get(this.level());
      islandStatsStorage.m_77762_();
   }

   public boolean eligibleToOpen(String key) {
      Optional<TaovFactionData> factionOpt = TaovIslandUtils.getFactionAt(this.level(), this.m_58899_());
      if (factionOpt.isEmpty()) {
         return false;
      } else {
         TaovFactionData faction = factionOpt.get();
         IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, key);
         return !relation.status.equals(IslandStatus.CONFLICT);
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
               if (stack.m_41720_() instanceof TimedTradeStockItem ts) {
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

               if (stack.m_41720_() instanceof DeliveryStockItem var11) {
                  ;
               }

               return true;
            }
         }
      }
   }

   public static boolean correctDelivery(ItemStack stack, BlockPos pos, ServerPlayer player) {
      if (stack.m_41720_() instanceof DeliveryStockItem ds) {
         if (!stack.m_41782_()) {
            return false;
         } else {
            CompoundTag tag = stack.m_41783_();
            if (!tag.m_128441_("Destination")) {
               return false;
            } else {
               BlockPos dest = BlockPos.m_122022_(tag.m_128454_("Destination"));
               if (dest.m_123333_(pos) > 384) {
                  player.m_213846_(Component.m_237115_("message.taov_core.harbor_shop.illegal_trade.wrong_delivery"));
                  return false;
               } else {
                  return true;
               }
            }
         }
      } else {
         return true;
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

   public HarborShopOffeTransfer getAvailableOffers(TaovPlayerStatsData playerData, String key) {
      List<HarborShopOffersV1> availableOffers = new ArrayList<>();
      List<Integer> index = new ArrayList<>();
      Optional<TaovFactionData> factionOption = TaovIslandUtils.getFactionAt(this.level(), this.m_58899_());
      if (factionOption.isEmpty()) {
         return new HarborShopOffeTransfer(availableOffers, index);
      } else {
         TaovFactionData faction = factionOption.get();
         IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, key);
         int playerLevel = playerData.playerLevel;

         for (int i = 0; i < this.offers.size(); i++) {
            HarborShopOffersV1 offer = this.offers.get(i);
            if (playerLevel >= offer.requiredLevel && (!offer.allyStock || relation.isAlly) && !(relation.friendliness < offer.requiredFriendliness)) {
               availableOffers.add(offer);
               index.add(i);
            }
         }

         return new HarborShopOffeTransfer(availableOffers, index);
      }
   }

   @Override
   public BuildingType getBuildingType() {
      return BuildingType.TRADE_CENTER;
   }

   public void refreshOffers() {
      TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get((ServerLevel)this.f_58857_);
      TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
      int currentDay = worldData.days;
      if (this.days != currentDay) {
         this.days = currentDay;
         BlockPos pos = this.m_58899_();
         Optional<TaovIslandStatsData> islandData = TaovIslandUtils.getIslandAt((ServerLevel)this.f_58857_, pos);
         if (!islandData.isEmpty()) {
            TaovIslandStatsData island = islandData.get();
            TaovFactionData faction = TaovFactionStorage.get(this.level()).get(island.faction);
            if (faction != null) {
               this.offers.clear();
               int islandLevel = island.properties.islandLevel;
               double economyLevel = faction.factionProperties.economyLevel;
               double usableVault = (double)faction.factionProperties.vault - TaovIslandUtils.getNeutralVault(economyLevel);
               double priceModifier = worldData.worldPeriodicalProperties.priceModifier();
               List<BuildingData> buildings = TaovIslandUtils.collectBuildings(island);
               List<HarborBuildingData> harbors = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.HARBOR);
               if (island.properties.development < 0.45 && island.properties.food < 1.3 * (double)islandLevel && usableVault > 0.0) {
                  int stockCount = (int)Math.min(
                     Math.min((1.5 * (double)islandLevel - island.properties.food) / TaovIslandUtils.FOOD_PER_STOCK, 18.0), usableVault / 40.0
                  );
                  stockCount = Math.max(stockCount, 0);
                  int price = Math.min((int)(20.0 / (island.properties.development + 0.1) * 0.95 * priceModifier), 180);
                  this.offers
                     .add(new HarborShopOffersV1(new ItemStack(TaovItems.FOOD_TRADE_STOCK, 1), ItemStack.f_41583_, stockCount, price, false, true, 1, 1));
               }

               if (island.properties.development > 0.65 && island.properties.food > 1.05 * (double)islandLevel) {
                  int stockCount = Math.min((int)((island.properties.food - 1.05 * (double)islandLevel) / TaovIslandUtils.FOOD_PER_STOCK), 20);
                  int price = Math.min((int)(20.0 / (island.properties.development + 0.1) * priceModifier), 180);
                  this.offers
                     .add(new HarborShopOffersV1(ItemStack.f_41583_, new ItemStack(TaovItems.FOOD_TRADE_STOCK, 1), stockCount, price, true, false, 1, 1));
               }

               for (IndustryType type : IndustryType.values()) {
                  double amount = type.getAmountInCargo(island);
                  if (amount > (double)(islandLevel * 5 + 3)) {
                     int stockCount = Math.max((int)(amount - (double)(islandLevel * 5 + 2)), 0);
                     int price = (int)(40.0 * priceModifier);
                     this.offers
                        .add(new HarborShopOffersV1(ItemStack.f_41583_, new ItemStack(type.getAssociatedTradeStock(), 1), stockCount, price, true, false, 1, 1));
                  } else if (amount < (double)(islandLevel * 5 + 3) && faction.factionProperties.vault > 500 * islandLevel) {
                     int stockCount = Math.max((int)((double)(islandLevel * 5 + 2) - amount), 0);
                     int price = (int)(65.0 * priceModifier);
                     this.offers
                        .add(new HarborShopOffersV1(new ItemStack(type.getAssociatedTradeStock(), 1), ItemStack.f_41583_, stockCount, price, false, true, 1, 1));
                  }
               }

               this.addOfferList("taov_core:island_bonus", islandLevel, false, 0.45);
               List<HarborShopOffersV1> shipdock = new ArrayList<>();

               for (HarborBuildingData harbor : harbors) {
                  for (IslandShipdockUnit ship : harbor.harbor) {
                     if (ship.multiuse) {
                        shipdock.add(TaovTradeUtils.addShipdockOffer(ship, priceModifier));
                     }
                  }
               }

               TaovTradeUtils.setOfferFriendliness(shipdock, false, 0.65);
               this.offers.addAll(shipdock);
               int islandCount = TaovMathUtils.randIntInclusive(1, 2);
               if (islandCount > 0) {
                  List<TaovIslandStatsData> allIslandsNearby = TaovIslandUtils.getIslandInRangeExcludeSelf(this.level(), pos, islandLevel * 2000 + 4000);
                  int maxStock = Math.min(24, Math.max(1, (int)((double)islandLevel * island.properties.development) * 3 + 7));
                  List<TaovIslandStatsData> islandPicked = TaovMathUtils.pickRandom(allIslandsNearby, islandCount);
                  if (!islandPicked.isEmpty()) {
                     for (TaovIslandStatsData islandDest : islandPicked) {
                        this.offers.add(TaovTradeUtils.addNormalIslandDeliveryOffer(islandDest, TaovMathUtils.randIntInclusive(1, maxStock)));
                     }
                  }
               }

               this.offers.add(TaovTradeUtils.receiveNormalIslandDeliveryOffer());
               this.m_6596_();
            }
         }
      }
   }

   public void addOfferList(String group, int number, boolean allyStock, double requiredFriendliness) {
      List<HarborShopOffersV1> list = HarborShopOfferList.get(group);
      if (!list.isEmpty()) {
         if (number < 0 || list.size() < number) {
            number = list.size();
         }

         List<HarborShopOffersV1> copied = list.stream().map(HarborShopOffersV1::copy).toList();
         TaovTradeUtils.setOfferFriendliness(copied, allyStock, requiredFriendliness);
         this.offers.addAll(TaovMathUtils.weightedSampleUnique(copied, number));
      }
   }

   public List<HarborShopOffersV1> randomizeOffers(List<HarborShopOffersV1> offers, double stockWave, double priceWave) {
      offers.forEach(offer -> {
         offer.emeraldPrice = (int)((double)offer.emeraldPrice * (priceWave * 2.0 * Math.random() + 1.0 - priceWave));
         offer.stock = (int)Math.max(Math.round((double)offer.stock * (stockWave * 2.0 * Math.random() + 1.0 - stockWave)), 1L);
      });
      return offers;
   }

   @Override
   public boolean noBuilding() {
      return true;
   }

   public int getDays() {
      return this.days;
   }

   public void setDays(int days) {
      this.days = days;
   }
}
