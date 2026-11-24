package com.verr1.taov.entities.npcs.trade_npc;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffeTransfer;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferList;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersGroup;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.entities.npcs.TaovBaseNpc;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovTeamUtils;
import com.verr1.taov.util.TaovTradeUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class TradeNpc extends TaovBaseNpc {
   private final List<HarborShopOffersV1> offers = new ArrayList<>();
   private final List<HarborShopOffersGroup> groups = new ArrayList<>();
   public static final Serializer<List<HarborShopOffersV1>> OFFERS_SER = SerializeUtils.ofList(HarborShopOffersV1.SER);
   public static final Serializer<List<HarborShopOffersGroup>> GROUP_SER = SerializeUtils.ofList(HarborShopOffersGroup.SER);

   public TradeNpc(EntityType<? extends TaovBaseNpc> entity, Level level) {
      super(entity, level);
   }

   public static Builder createAttributes() {
      return Mob.m_21552_().m_22268_(Attributes.f_22279_, 0.15).m_22268_(Attributes.f_22277_, 32.0).m_22268_(Attributes.f_22276_, 48.0);
   }

   protected InteractionResult m_6071_(Player player, InteractionHand hand) {
      Level level = this.m_9236_();
      if (!level.f_46443_) {
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get((ServerLevel)level);
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(TaovTeamUtils.getPlayerDataKey((ServerPlayer)player));
         HarborShopOffeTransfer transfer = this.getAvailableOffers(playerData);
         TaovNetworks.openNpcTradeTo((ServerPlayer)player, this.m_19879_(), transfer.offers, transfer.index);
      }

      return super.m_6071_(player, hand);
   }

   protected void m_8099_() {
      super.m_8099_();
      this.f_21345_.m_25352_(0, new FloatGoal(this));
      this.f_21345_.m_25352_(5, new WaterAvoidingRandomStrollGoal(this, 1.0));
      this.f_21345_.m_25352_(6, new LookAtPlayerGoal(this, Player.class, 6.0F));
      this.f_21345_.m_25352_(7, new RandomLookAroundGoal(this));
   }

   public boolean buy(ServerPlayer player, int serverIndex, int tradeAmount) {
      HarborShopOffersV1 o = this.offers.get(serverIndex);
      if (o.itemSold.m_41619_() && o.itemPurchase.m_41619_()) {
         return false;
      } else if (o.stock - tradeAmount < 0) {
         return false;
      } else {
         TaovPlayerStatsStorage playerStats = TaovPlayerStatsStorage.get(player.m_284548_());
         TaovPlayerStatsData playerData = playerStats.getOrCreate(TaovTeamUtils.getPlayerDataKey(player));
         if (playerData.playerLevel < o.requiredLevel) {
            return false;
         } else {
            Inventory inv = player.m_150109_();
            int needed = 0;
            int have = 0;
            if (!o.itemPurchase.m_41619_()) {
               needed = o.itemPurchase.m_41613_() * tradeAmount;

               for (int i = 0; i < inv.m_6643_(); i++) {
                  ItemStack st = inv.m_8020_(i);
                  if (!st.m_41619_() && ItemStack.m_41656_(st, o.itemPurchase)) {
                     have += st.m_41613_();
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
               if (!o.isCharging && price > 0) {
                  if (Math.random() < TaovTradeUtils.getStockDetentionChance(playerData)) {
                     player.m_213846_(Component.m_237115_("message.taov_core.harbor_shop.stock_seized"));
                  } else {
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

                  for (int ix = 0; ix < tradeAmount; ix++) {
                     if (!player.m_36356_(toGive.m_41777_())) {
                        player.m_36176_(toGive.m_41777_(), false);
                     }
                  }
               }

               if (o.stock > tradeAmount) {
                  o.stock -= tradeAmount;
               }

               return true;
            }
         }
      }
   }

   public void handleTrade(ServerPlayer player, Map<Integer, Integer> cart) {
      if (!this.m_9236_().f_46443_) {
         ServerLevel serverLevel = (ServerLevel)this.m_9236_();

         for (Entry<Integer, Integer> entry : cart.entrySet()) {
            this.buy(player, entry.getKey(), entry.getValue());
         }

         TaovIslandStatsStorage islandStatsStorage = TaovIslandStatsStorage.get(serverLevel);
         islandStatsStorage.m_77762_();
      }
   }

   public void setNewOffers(List<HarborShopOffersV1> list) {
      this.offers.clear();
      this.offers.addAll(list);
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

   public void addOfferList(String group, double stockWave, double priceWave, int number) {
      List<HarborShopOffersV1> list = HarborShopOfferList.get(group);
      if (!list.isEmpty()) {
         if (number < 0 || list.size() < number) {
            number = list.size();
         }

         this.offers.addAll(TaovMathUtils.weightedSampleUnique(TaovTradeUtils.randomizeOffers(list, stockWave, priceWave), number));
      }
   }

   @Override
   public void onDaysChanges(int day, ServerLevel serverLevel) {
      this.addOfferList("taov_core:harbor_common", 0.0, 0.0, 8);
   }

   @Override
   public void m_8119_() {
      super.m_8119_();
   }

   @Override
   public void m_7380_(CompoundTag tag) {
      super.m_7380_(tag);
      tag.m_128365_("Offers", OFFERS_SER.serialize(this.offers));
   }

   @Override
   public void m_7378_(CompoundTag tag) {
      super.m_7378_(tag);
      if (tag.m_128441_("Offers")) {
         this.offers.clear();
         this.offers.addAll((Collection<? extends HarborShopOffersV1>)OFFERS_SER.deserialize(tag.m_128469_("Offers")));
      }
   }
}
