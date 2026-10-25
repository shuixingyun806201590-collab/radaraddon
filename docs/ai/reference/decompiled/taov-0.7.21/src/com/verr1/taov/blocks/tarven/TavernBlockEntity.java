package com.verr1.taov.blocks.tarven;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.Lang;
import com.verr1.taov.blocks.TaovNPCBlockBase;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferGroupLoader;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersGroup;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.entities.npcs.TaovBaseNpc;
import com.verr1.taov.entities.npcs.trade_npc.TradeNpc;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.util.TaovTradeUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class TavernBlockEntity extends TaovNPCBlockBase implements IHaveGoggleInformation {
   public String pool = "taov_core:normal_group";

   public TavernBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerString(this::getPool, this::setPool, TaovNetKeys.POOL);
   }

   @Override
   public Entity configureNpc() {
      TradeNpc npc = new TradeNpc((EntityType<? extends TaovBaseNpc>)TaovEntities.TRADE_NPC.get(), this.level());
      List<HarborShopOffersGroup> groups = HarborShopOfferGroupLoader.INSTANCE.get(this.pool);
      List<HarborShopOffersV1> offers = new ArrayList<>();

      for (HarborShopOffersGroup group : groups) {
         offers.addAll(TaovTradeUtils.addOfferListFromGroup(group, TaovTradeUtils.getPriceCoef(this.level())));
      }

      npc.setNewOffers(offers);
      npc.setLifetime(this.npcLifetime);
      String npcName = this.pool;
      npc.m_6593_(Component.m_237115_("npc." + npcName.replace(":", ".").replace("/", ".")));
      npc.m_20340_(true);
      return npc;
   }

   public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
      Lang.translate("goggle.taov_core.tavern.regenerate", new Object[]{this.getRegeneratePrice()}).style(ChatFormatting.GOLD).forGoggles(tooltip);
      return true;
   }

   @Override
   public EntityType<? extends Entity> getSpawnEntityType() {
      return (EntityType<? extends Entity>)TaovEntities.TRADE_NPC.get();
   }

   @Override
   public void tickServer() {
      super.tickServer();
   }

   @Override
   public void lazyTickServer() {
   }

   public String getPool() {
      return this.pool;
   }

   public void setPool(String pool) {
      this.pool = pool;
   }
}
