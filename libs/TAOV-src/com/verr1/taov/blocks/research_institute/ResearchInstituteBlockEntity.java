package com.verr1.taov.blocks.research_institute;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovNPCBlockBase;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.entities.npcs.TaovBaseNpc;
import com.verr1.taov.entities.npcs.trade_npc.TradeNpc;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.util.TaovTeamUtils;
import com.verr1.taov.util.TaovTechTreeUtils;
import com.verr1.taov.util.TaovTradeUtils;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class ResearchInstituteBlockEntity extends TaovNPCBlockBase {
   public String pool = "taov_core:example";

   public ResearchInstituteBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::getPool, this::setPool, SerializeUtils.STRING, TaovNetKeys.POOL);
   }

   public Entity configureNpcFromTech(String playerKey) {
      TaovTeamTechStorage techStorage = TaovTeamTechStorage.get(this.level());
      TaovTeamTechTreeData techData = techStorage.getOrCreate(playerKey);
      TradeNpc npc = new TradeNpc((EntityType<? extends TaovBaseNpc>)TaovEntities.TRADE_NPC.get(), this.level());
      List<HarborShopOffersV1> offers = TaovTechTreeUtils.getOffersFromTech(techData, this.pool);
      TaovTradeUtils.setOfferPriceChange(offers, TaovTradeUtils.getPriceCoef(this.level()));
      npc.setNewOffers(offers);
      npc.setLifetime(this.npcLifetime);
      String npcName = this.pool;
      npc.m_6593_(Component.m_237115_("npc.tech." + npcName.replace(":", ".").replace("/", ".")));
      npc.m_20340_(true);
      return npc;
   }

   public void tryGenerateNpcFromTech(ServerPlayer player) {
      this.entityIds.removeIf(id -> {
         Entity entity = this.level().m_8791_(id);
         return entity == null || entity.m_213877_() || entity.m_6095_() != this.getSpawnEntityType();
      });
      if (this.entityIds.isEmpty()) {
         Optional<BlockPos> tryGeneratePos = this.findGenerationPos();
         if (!tryGeneratePos.isEmpty()) {
            String playerKey = TaovTeamUtils.getPlayerDataKey(player);
            Entity npc = this.configureNpcFromTech(playerKey);
            BlockPos genPos = tryGeneratePos.get();
            npc.m_6034_((double)genPos.m_123341_() + 0.5, (double)genPos.m_123342_(), (double)genPos.m_123343_() + 0.5);
            npc.m_5997_(0.0, 0.2, 0.0);
            if (npc instanceof TaovBaseNpc bnpc) {
               bnpc.m_7292_(new MobEffectInstance(MobEffects.f_19619_, 200, 0, false, false));
            }

            this.entityIds.add(npc.m_20148_());
            this.level().m_7967_(npc);
         }
      }
   }

   @Override
   public boolean shouldGenerateNpc() {
      return false;
   }

   public String getPool() {
      return this.pool;
   }

   public void setPool(String pool) {
      this.pool = pool;
   }
}
