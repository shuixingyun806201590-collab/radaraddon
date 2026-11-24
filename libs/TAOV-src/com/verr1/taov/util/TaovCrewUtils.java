package com.verr1.taov.util;

import com.verr1.taov.entities.npcs.TaovBaseNpc;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.CrewAttributes;
import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import com.verr1.taov.index.TaovEntities;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;

public class TaovCrewUtils {
   public static final String PROFESSION_PREFIX = "profession.taov_core";

   public static BaseCrewNpc createCrew(ServerLevel level, CrewProfession profession, double attributeFactor) {
      BaseCrewNpc crew = new BaseCrewNpc((EntityType<? extends TaovBaseNpc>)TaovEntities.CREW_NPC.get(), level);
      crew.crewProperties.profession = profession;
      crew.crewProperties.crewAttributes = CrewAttributes.generateAttributes(attributeFactor);
      crew.m_21051_(Attributes.f_22276_).m_22100_((double)profession.professionMaxHealth());
      crew.crewProperties.saturation = 60.0;
      crew.crewProperties.sanitary = 80.0;
      crew.syncProfession();
      return crew;
   }

   public static CrewProperties createCrewProperty(CrewProfession profession, double attributeFactor) {
      CrewProperties property = CrewProperties.getDefault();
      property.profession = profession;
      property.crewAttributes = CrewAttributes.generateAttributes(attributeFactor);
      property.saturation = 60.0;
      property.sanitary = 80.0;
      return property;
   }

   public static BaseCrewNpc createCrewFromProperty(ServerLevel level, CrewProfession profession, CrewProperties property) {
      BaseCrewNpc crew = new BaseCrewNpc((EntityType<? extends TaovBaseNpc>)TaovEntities.CREW_NPC.get(), level);
      crew.crewProperties = property;
      crew.m_21051_(Attributes.f_22276_).m_22100_((double)profession.professionMaxHealth());
      crew.syncProfession();
      return crew;
   }

   public static Optional<BlockPos> findGenerationPos(ServerLevel level, BlockPos selfPos, int generateRadius) {
      BlockPos genPos = new BlockPos(
         selfPos.m_123341_() + randomizeAxisPoint(generateRadius), selfPos.m_123342_() - 2, selfPos.m_123343_() + randomizeAxisPoint(generateRadius)
      );

      for (int i = 0; i <= 10; i++) {
         if (isGeneratePointValid(genPos, level)) {
            return Optional.of(genPos);
         }

         genPos = genPos.m_7494_();
      }

      return Optional.empty();
   }

   public static boolean isGeneratePointValid(BlockPos pos, ServerLevel level) {
      return level.m_8055_(pos).m_60795_() && level.m_8055_(pos.m_7494_()).m_60795_();
   }

   public static int randomizeAxisPoint(int dist) {
      return (int)((double)dist * Math.random() - (double)dist / 2.0);
   }

   public static CompoundTag serializeCrew(BaseCrewNpc crew) {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("CrewProperties", CrewProperties.SER.serialize(crew.crewProperties));
      return tag;
   }

   public static BaseCrewNpc deserializeCrew(CrewProperties crewProperties, ServerLevel level) {
      BaseCrewNpc crew = new BaseCrewNpc((EntityType<? extends TaovBaseNpc>)TaovEntities.CREW_NPC.get(), level);
      crew.crewProperties = crewProperties;
      crew.m_21051_(Attributes.f_22276_).m_22100_((double)crew.crewProperties.profession.professionMaxHealth());
      return crew;
   }

   public static <T extends Entity> List<T> getEntitiesOfClassInAABB(ServerLevel level, AABB box, Class<T> entityClass) {
      return level.m_6443_(entityClass, box, entity -> entity.m_6084_());
   }

   public static List<BaseCrewNpc> getCrewsByProfessionInAABB(ServerLevel level, AABB box, CrewProfession profession) {
      return level.m_6443_(BaseCrewNpc.class, box, entity -> entity.m_6084_() && entity.crewProperties.profession.equals(profession));
   }

   public Optional<BaseCrewNpc> getCrewByProfessionInAABB(ServerLevel level, AABB box, CrewProfession profession) {
      List<BaseCrewNpc> npcList = getCrewsByProfessionInAABB(level, box, profession);
      return npcList.isEmpty() ? Optional.empty() : Optional.ofNullable(npcList.get(0));
   }

   public static double getEvaluatedWorkLevel(CrewProperties crewProperties) {
      double raw = (double)crewProperties.professionLevel;
      if (crewProperties.saturation < 60.0) {
         raw *= crewProperties.saturation / 60.0 * 0.5 + 0.5;
      }

      return raw;
   }

   public static boolean isAvailableBed(Level level, BlockPos bedPos) {
      BlockState state = level.m_8055_(bedPos);
      if (!(state.m_60734_() instanceof BedBlock)) {
         return false;
      } else {
         return !state.m_61138_(BedBlock.f_49441_) ? false : !(Boolean)state.m_61143_(BedBlock.f_49441_);
      }
   }

   public static BlockPos getBedHeadPos(Level level, BlockPos pos) {
      BlockState state = level.m_8055_(pos);
      if (!(state.m_60734_() instanceof BedBlock)) {
         return pos;
      } else {
         BedPart part = (BedPart)state.m_61143_(BedBlock.f_49440_);
         Direction facing = (Direction)state.m_61143_(BedBlock.f_54117_);
         return part == BedPart.HEAD ? pos : pos.m_121945_(facing);
      }
   }
}
