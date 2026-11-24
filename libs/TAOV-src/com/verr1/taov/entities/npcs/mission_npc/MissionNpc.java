package com.verr1.taov.entities.npcs.mission_npc;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.Config;
import com.verr1.taov.entities.npcs.TaovBaseNpc;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovMissionStorage;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.items.npc_tool.NPCToolItem;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class MissionNpc extends TaovBaseNpc {
   private final List<TaovMissionUnit> missions = new ArrayList<>();
   public static final Serializer<List<TaovMissionUnit>> MISSION_SER = SerializeUtils.ofList(TaovMissionUnit.SER);

   public MissionNpc(EntityType<? extends TaovBaseNpc> entity, Level level) {
      super(entity, level);
   }

   public static Builder createAttributes() {
      return Mob.m_21552_().m_22268_(Attributes.f_22279_, 0.15).m_22268_(Attributes.f_22277_, 32.0).m_22268_(Attributes.f_22276_, 48.0);
   }

   protected InteractionResult m_6071_(Player player, InteractionHand hand) {
      Level level = this.m_9236_();
      if (!level.f_46443_) {
         if (player.m_21120_(hand).m_41720_() instanceof NPCToolItem) {
            return super.m_6071_(player, hand);
         }

         TaovNetworks.openNpcMissionTo((ServerPlayer)player, this.m_19879_(), this.missions);
      }

      return super.m_6071_(player, hand);
   }

   public void claimMission(ServerPlayer player, int index) {
      if (!this.m_9236_().f_46443_) {
         TaovMissionUnit mission = this.missions.get(index);
         if (mission == null) {
            return;
         }

         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovMissionStorage missionStorage = TaovMissionStorage.get((ServerLevel)this.m_9236_());
         TaovMissionData missionData = missionStorage.getOrCreate(playerKey);
         if (missionData.missions.size() >= (Integer)Config.MAX_MISSION_COUNT.get()) {
            return;
         }

         missionData.missions.add(mission);

         for (AbstractMissionTask task : mission.tasks) {
            task.onClaim((ServerLevel)this.m_9236_(), player);
         }

         for (AbstractMissionReward reward : mission.rewards) {
            reward.onClaim((ServerLevel)this.m_9236_(), player);
         }

         missionStorage.m_77762_();
         this.missions.remove(index);
      }
   }

   protected void m_8099_() {
      super.m_8099_();
      this.f_21345_.m_25352_(0, new FloatGoal(this));
      this.f_21345_.m_25352_(5, new WaterAvoidingRandomStrollGoal(this, 1.0, 900.0F));
      this.f_21345_.m_25352_(6, new LookAtPlayerGoal(this, Player.class, 6.0F));
      this.f_21345_.m_25352_(7, new RandomLookAroundGoal(this));
   }

   @Override
   public void m_7380_(CompoundTag tag) {
      super.m_7380_(tag);
      tag.m_128365_("Missions", MISSION_SER.serialize(this.missions));
   }

   @Override
   public void m_7378_(CompoundTag tag) {
      super.m_7378_(tag);
      if (tag.m_128441_("Missions")) {
         this.missions.clear();
         this.missions.addAll((Collection<? extends TaovMissionUnit>)MISSION_SER.deserialize(tag.m_128469_("Missions")));
      }
   }

   public void setMissions(List<TaovMissionUnit> missions) {
      this.missions.clear();
      this.missions.addAll(missions);
   }
}
