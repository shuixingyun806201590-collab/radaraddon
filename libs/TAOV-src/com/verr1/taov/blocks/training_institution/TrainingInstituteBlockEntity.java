package com.verr1.taov.blocks.training_institution;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.util.TaovCrewUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovTradeUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class TrainingInstituteBlockEntity extends TaovIslandBase {
   public List<CrewProperties> crews = new ArrayList<>();
   public int instituteLevel = 1;
   public CrewProfession crewProfession = CrewProfession.GUNNER;
   public int maxCrews = 8;

   public TrainingInstituteBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::getCrew, this::setCrew, SerializeUtils.ofList(CrewProperties.SER), TaovNetKeys.CREW);
      this.registerSynchronizable(this::getInstituteLevel, this::setInstituteLevel, SerializeUtils.INT, TaovNetKeys.INSTITUTE_LEVEL);
      this.registerSynchronizable(this::getCrewProfession, this::setCrewProfession, SerializeUtils.ofEnum(CrewProfession.class), TaovNetKeys.CREW_PROFESSION);
      this.registerInt(this::getMaxCrews, this::setMaxCrews, TaovNetKeys.MAX_NPC);
   }

   @Override
   public void scheduledTickServer(long time, int timeGap) {
      int expGained = (int)((double)timeGap / 1200.0 * (double)expPerMinute(this.instituteLevel));
      int maxTrainLevel = getMaxInstituteTrainLevel(this.instituteLevel);

      for (CrewProperties crew : this.crews) {
         int maxLevel = Math.min(maxTrainLevel, crew.profession.getMaxProfessionLevel(crew.crewAttributes));
         if (crew.professionLevel < maxLevel) {
            TrainingContext context = getExperienceForUpgrade(crew.professionLevel, (double)crew.experience, (double)expGained);
            crew.professionLevel = Math.min(context.toLevel(), maxLevel);
            crew.experience = context.expLeft();
         }
      }
   }

   public static int expPerMinute(int instituteLevel) {
      return 10 + instituteLevel * 10;
   }

   public static int getMaxInstituteTrainLevel(int instituteLevel) {
      return instituteLevel * 20;
   }

   public static TrainingContext getExperienceForUpgrade(int level, double storedExp, double gainedExp) {
      double E = storedExp + gainedExp;
      double A = 2.0;
      double B = 40.0;
      double C = A * (double)level - A / 2.0 + B;
      int k = (int)Math.floor((-C + Math.sqrt(C * C + 2.0 * A * E)) / A);
      double usedExp = A / 2.0 * (double)k * (double)k + C * (double)k;
      int newLevel = level + k;
      int remainingExp = (int)(E - usedExp);
      return new TrainingContext(newLevel, remainingExp);
   }

   public boolean payAndUpgrade(ServerPlayer player) {
      Optional<TaovSafeSpotData> safespotOpt = TaovIslandUtils.getSafespotAt(this.m_58899_(), this.level());
      if (safespotOpt.isEmpty()) {
         player.m_213846_(Component.m_237115_("message.taov_core.training_institute.not_in_safespot"));
         return false;
      } else {
         TaovSafeSpotData safespot = safespotOpt.get();
         if (this.instituteLevel >= safespot.harborLevel) {
            player.m_213846_(Component.m_237115_("message.taov_core.training_institute.gapped"));
            return false;
         } else {
            int charge = getPriceForUpgrade(this.instituteLevel, this.crewProfession);
            if (!TaovTradeUtils.consumeEmeraldsInPack(player, charge)) {
               player.m_213846_(Component.m_237115_("message.taov_core.training_institute.no_money"));
               return false;
            } else {
               this.instituteLevel++;
               this.m_6596_();
               return true;
            }
         }
      }
   }

   public static int getPriceForUpgrade(int curLvl, CrewProfession crewProfession) {
      return (int)((double)(curLvl * 350 - 200) * crewProfession.upgradeCostMultiplier());
   }

   public void addCrewToInstitute(List<BaseCrewNpc> crews) {
      int crewCount = this.crews.size();
      List<BaseCrewNpc> toDiscard = new ArrayList<>();

      for (BaseCrewNpc crew : crews) {
         if (!crew.m_213877_()) {
            CrewProperties crewProperty = crew.crewProperties;
            if (crewCount >= this.maxCrews) {
               break;
            }

            if (crewProperty.profession.equals(CrewProfession.ROOKIE)) {
               crewProperty.profession = this.crewProfession;
            }

            if (crewProperty.profession.equals(this.crewProfession)) {
               this.crews.add(crewProperty);
               toDiscard.add(crew);
               crewCount++;
            }
         }
      }

      toDiscard.forEach(Entity::m_146870_);
      if (!toDiscard.isEmpty()) {
         this.m_6596_();
      }
   }

   public void endTraining(int crewIndex) {
      Optional<BlockPos> tryGeneratePos = TaovCrewUtils.findGenerationPos(this.level(), this.m_58899_(), 4);
      if (!tryGeneratePos.isEmpty()) {
         if (crewIndex < this.crews.size()) {
            CrewProperties props = this.crews.get(crewIndex);
            if (props != null) {
               BaseCrewNpc crew = TaovCrewUtils.deserializeCrew(props, this.level());
               BlockPos genPos = tryGeneratePos.get();
               crew.syncProfession();
               crew.m_6034_((double)genPos.m_123341_() + 0.5, (double)genPos.m_123342_(), (double)genPos.m_123343_() + 0.5);
               crew.m_5997_(0.0, 0.2, 0.0);
               this.level().m_7967_(crew);
               this.crews.remove(crewIndex);
               this.m_6596_();
            }
         }
      }
   }

   public List<CrewProperties> getCrew() {
      return this.crews;
   }

   public void setCrew(List<CrewProperties> crews) {
      this.crews = crews;
   }

   public int getInstituteLevel() {
      return this.instituteLevel;
   }

   public void setInstituteLevel(int instituteLevel) {
      this.instituteLevel = instituteLevel;
   }

   public CrewProfession getCrewProfession() {
      return this.crewProfession;
   }

   public void setCrewProfession(CrewProfession crewProfession) {
      this.crewProfession = crewProfession;
   }

   public int getMaxCrews() {
      return this.maxCrews;
   }

   public void setMaxCrews(int maxCrews) {
      this.maxCrews = maxCrews;
   }
}
