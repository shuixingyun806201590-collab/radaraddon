package com.verr1.taov.blocks.guild;

import com.verr1.taov.blocks.TaovNPCBlockBase;
import com.verr1.taov.entities.npcs.TaovBaseNpc;
import com.verr1.taov.entities.npcs.mission_npc.MissionNpc;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.reward.IslandFriendlinessMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMissionUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class GuildBlockEntity extends TaovNPCBlockBase {
   public String pool = "taov_core:common_missions";
   public boolean isMiddleMan = false;
   public int maxMissions = 1;

   public GuildBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerString(this::getPool, this::setPool, TaovNetKeys.POOL);
      this.registerBoolean(this::isMiddleMan, this::setMiddleMan, TaovNetKeys.IS_MIDDLEMAN);
      this.registerInt(this::getMaxMissions, this::setMaxMissions, TaovNetKeys.MAX_MISSIONS);
   }

   @Override
   public Entity configureNpc() {
      MissionNpc npc = new MissionNpc((EntityType<? extends TaovBaseNpc>)TaovEntities.MISSION_NPC.get(), this.level());
      List<TaovMissionUnit> missions = new ArrayList<>();
      int missionLevel = 1;
      Optional<TaovSafeSpotData> safeSpotOption = TaovIslandUtils.getSafespotAt(this.m_58899_(), this.level());
      if (safeSpotOption.isPresent()) {
         TaovSafeSpotData safeSpot = safeSpotOption.get();
         missionLevel = Math.min(Math.max((safeSpot.range - 150) / 100, 1), 5);
      }

      if (this.isMiddleMan) {
         for (TaovIslandStatsData island : TaovIslandUtils.getIslandInRange(this.level(), this.m_58899_(), missionLevel * 3500 + 1000)) {
            int distance = TaovIslandUtils.distanceBetween(island.pos, this.m_58899_());
            int strength = distance / 80 + 80;
            if (island.properties.friendliness < 0.75) {
               TaovMissionUnit mission = TaovMissionUnit.getDefault();
               mission.tasks.addAll(TaovMissionUtils.rollMissionTasks("taov_core:middleman", strength, missionLevel));
               mission.rewards.add(IslandFriendlinessMissionReward.of(island.pos.m_121878_(), island.name, island.second_name, 0.3));
               missions.add(mission);
            }

            if (island.properties.friendliness > 0.3) {
               TaovMissionUnit mission = TaovMissionUnit.getDefault();
               mission.tasks.addAll(TaovMissionUtils.rollMissionTasks("taov_core:middleman", (int)((double)strength * 0.75), missionLevel));
               mission.rewards.add(IslandFriendlinessMissionReward.of(island.pos.m_121878_(), island.name, island.second_name, -0.35));
               missions.add(mission);
            }
         }
      } else {
         for (int i = 0; i < this.getMaxMissions(); i++) {
            TaovMissionUnit mission = TaovMissionUtils.generateMission(this.pool, TaovMissionUtils.rollMissionValue(missionLevel), missionLevel);

            for (AbstractMissionTask task : mission.tasks) {
               task.initProcess(this.level(), this.m_58899_(), missionLevel);
            }

            missions.add(mission);
         }
      }

      npc.setMissions(missions);
      npc.setLifetime(this.npcLifetime);
      String npcName = this.pool;
      npc.m_6593_(Component.m_237115_("npc." + npcName.replace(":", ".").replace("/", ".")));
      npc.m_20340_(true);
      return npc;
   }

   @Override
   public EntityType<? extends Entity> getSpawnEntityType() {
      return (EntityType<? extends Entity>)TaovEntities.MISSION_NPC.get();
   }

   public static List<ServerPlayer> getPlayersAround(ServerLevel level, BlockPos pos) {
      List<ServerPlayer> players = new ArrayList<>();
      Vec3 posV3 = new Vec3((double)pos.m_123341_(), (double)pos.m_123342_(), (double)pos.m_123343_());
      AABB selfBox = AABB.m_165882_(posV3, 500.0, 200.0, 500.0);
      level.m_6443_(ServerPlayer.class, selfBox, players::add);
      return players;
   }

   @Override
   public boolean shouldGenerateNpc() {
      return super.shouldGenerateNpc();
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

   public boolean isMiddleMan() {
      return this.isMiddleMan;
   }

   public void setMiddleMan(boolean isMiddleMan) {
      this.isMiddleMan = isMiddleMan;
   }

   public int getMaxMissions() {
      return this.maxMissions;
   }

   public void setMaxMissions(int maxMissions) {
      this.maxMissions = maxMissions;
   }
}
