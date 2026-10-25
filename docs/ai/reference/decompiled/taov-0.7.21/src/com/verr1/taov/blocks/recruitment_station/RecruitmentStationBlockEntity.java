package com.verr1.taov.blocks.recruitment_station;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import com.verr1.taov.entities.npcs.crew.RecruitableCrew;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.util.TaovCrewUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovTradeUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class RecruitmentStationBlockEntity extends TaovIslandBase {
   public int days = 0;
   public List<RecruitableCrew> recruitableCrew = new ArrayList<>();

   public RecruitmentStationBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::getDays, this::setDays, TaovNetKeys.DAYS);
      this.registerSynchronizable(this::getRecruitableCrew, this::setRecruitableCrew, SerializeUtils.ofList(RecruitableCrew.SER), TaovNetKeys.CREW);
   }

   public void recruitRookie(CrewProperties property, BlockPos crewPos) {
      BaseCrewNpc crew = TaovCrewUtils.createCrewFromProperty(this.level(), CrewProfession.ROOKIE, property);
      crew.m_6034_((double)crewPos.m_123341_() + 0.5, (double)crewPos.m_123342_(), (double)crewPos.m_123343_() + 0.5);
      crew.m_5997_(0.0, 0.2, 0.0);
      this.level().m_7967_(crew);
   }

   public boolean payAndRecruit(CrewProperties property, ServerPlayer player, int price) {
      Optional<BlockPos> posOption = TaovCrewUtils.findGenerationPos(this.level(), this.m_58899_(), 4);
      if (posOption.isEmpty()) {
         return false;
      } else {
         boolean consumed = TaovTradeUtils.consumeEmeraldsInPack(player, price);
         if (!consumed) {
            return false;
         } else {
            this.recruitRookie(property, posOption.get());
            return true;
         }
      }
   }

   public void refreshCandidates() {
      TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(this.level());
      int day = worldStorage.get(0L).days;
      if (day != this.days) {
         this.days = day;
         int recruitLevel = 1;
         Optional<TaovSafeSpotData> safeSpotOpt = TaovIslandUtils.getSafespotAt(this.m_58899_(), this.level());
         if (safeSpotOpt.isPresent()) {
            recruitLevel = safeSpotOpt.get().harborLevel;
         }

         this.recruitableCrew.clear();

         for (int i = 1; i <= recruitLevel; i++) {
            for (int j = 0; j < 3; j++) {
               int academyLevel = i * 20;
               int price = (int)((double)(i * 50 - 5) * (Math.random() * 0.4 + 0.8));
               this.recruitableCrew.add(new RecruitableCrew(price, TaovCrewUtils.createCrewProperty(CrewProfession.ROOKIE, (double)academyLevel)));
            }
         }
      }
   }

   @Override
   public void scheduledTickServer(long time, int timeGap) {
      super.scheduledTickServer(time, timeGap);
   }

   public void setDays(int days) {
      this.days = days;
   }

   public int getDays() {
      return this.days;
   }

   public List<RecruitableCrew> getRecruitableCrew() {
      return this.recruitableCrew;
   }

   public void setRecruitableCrew(List<RecruitableCrew> crew) {
      this.recruitableCrew = crew;
   }
}
