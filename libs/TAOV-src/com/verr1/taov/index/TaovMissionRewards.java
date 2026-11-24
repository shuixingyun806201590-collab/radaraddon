package com.verr1.taov.index;

import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.reward.EmeraldChequeMissionReward;
import com.verr1.taov.foundation.data.mission.reward.ExperienceMissionReward;
import com.verr1.taov.foundation.data.mission.reward.IslandFriendlinessMissionReward;
import com.verr1.taov.foundation.data.mission.reward.ItemStackMissionReward;
import com.verr1.taov.foundation.data.mission.reward.PreferenceChangeMissionReward;
import com.verr1.taov.foundation.data.mission.reward.RelationSupportMissionReward;
import com.verr1.taov.foundation.data.mission.reward.ReputationMissionReward;
import com.verr1.taov.foundation.data.mission.reward.ResearchPointMissionReward;
import com.verr1.taov.foundation.data.mission.reward.SafeSpotProgressMissionReward;
import com.verr1.taov.foundation.data.mission.reward.SafeSpotUpgradeMissionReward;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public final class TaovMissionRewards {
   private static final Map<String, Supplier<? extends AbstractMissionReward>> FACTORIES = new HashMap<>();
   private static boolean bootstrapped = false;

   private TaovMissionRewards() {
   }

   public static void register(String id, Supplier<? extends AbstractMissionReward> factory) {
      FACTORIES.put(id, factory);
   }

   public static void bootstrap() {
      if (!bootstrapped) {
         bootstrapped = true;
         register(ItemStackMissionReward.getId(), ItemStackMissionReward::new);
         register(IslandFriendlinessMissionReward.getId(), IslandFriendlinessMissionReward::new);
         register(ExperienceMissionReward.getId(), ExperienceMissionReward::new);
         register(EmeraldChequeMissionReward.getId(), EmeraldChequeMissionReward::new);
         register(ReputationMissionReward.getId(), ReputationMissionReward::new);
         register(ResearchPointMissionReward.getId(), ResearchPointMissionReward::new);
         register(SafeSpotUpgradeMissionReward.getId(), SafeSpotUpgradeMissionReward::new);
         register(SafeSpotProgressMissionReward.getId(), SafeSpotProgressMissionReward::new);
         register(RelationSupportMissionReward.getId(), RelationSupportMissionReward::new);
         register(PreferenceChangeMissionReward.getId(), PreferenceChangeMissionReward::new);
      }
   }

   public static AbstractMissionReward create(String id) {
      Supplier<? extends AbstractMissionReward> f = FACTORIES.get(id);
      return f.get();
   }
}
