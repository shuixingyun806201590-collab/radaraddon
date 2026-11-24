package com.verr1.taov.experimental_quest.legacy;

import com.verr1.taov.experimental_quest.api.QuestInstantiationContext;
import com.verr1.taov.experimental_quest.api.QuestSourceRef;
import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import com.verr1.taov.experimental_quest.instance.QuestInstance;
import com.verr1.taov.experimental_quest.service.QuestProgressEngine;
import com.verr1.taov.foundation.data.mission.json.RewardEntry;
import com.verr1.taov.foundation.data.mission.json.RewardEntryJsonReloadListener;
import com.verr1.taov.foundation.data.mission.json.TaskEntry;
import com.verr1.taov.foundation.data.mission.json.TaskEntryJsonReloadListener;
import com.verr1.taov.foundation.data.mission.reward.IslandFriendlinessMissionReward;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.nbt.CompoundTag;

public final class LegacyQuestGenerator {
   public QuestDefinition.PoolDefinition loadPool(String poolId) {
      List<QuestDefinition.TaskOfferDefinition> taskOffers = new ArrayList<>();
      List<QuestDefinition.RewardOfferDefinition> rewardOffers = new ArrayList<>();

      for (TaskEntry entry : resolveTaskEntries(poolId)) {
         taskOffers.add(LegacyQuestDefinitionFactory.fromTaskEntry(entry));
      }

      for (RewardEntry entry : resolveRewardEntries(poolId)) {
         rewardOffers.add(LegacyQuestDefinitionFactory.fromRewardEntry(entry));
      }

      return new QuestDefinition.PoolDefinition(poolId, taskOffers, rewardOffers);
   }

   public List<QuestDefinition.TaskDefinition> rollTaskDefinitions(String poolId, int value, int level) {
      List<QuestDefinition.TaskDefinition> tasks = new ArrayList<>();
      List<QuestDefinition.TaskOfferDefinition> byLevel = filterTaskOffersByLevel(this.loadPool(poolId).taskOffers, Math.max(1, level - 2), level);
      int taskIter = 0;

      for (int taskRemain = value; taskIter < 3; taskIter++) {
         List<QuestDefinition.TaskOfferDefinition> byValue = filterTaskOffersByValue(
            byLevel, (int)((double)value / (1.5 + (double)(2 * taskIter))), value / (1 + taskIter)
         );
         Optional<QuestDefinition.TaskOfferDefinition> selectedTask = selectTaskOffer(byValue);
         if (selectedTask.isPresent()) {
            tasks.add(selectedTask.get().template);
            taskRemain -= selectedTask.get().value;
         }

         if ((double)taskRemain / (double)value < 0.2) {
            break;
         }
      }

      return tasks;
   }

   public QuestDefinition generateDefinition(String poolId, int value, int level) {
      QuestDefinition.PoolDefinition pool = this.loadPool(poolId);
      List<QuestDefinition.TaskDefinition> selectedTasks = new ArrayList<>();
      List<QuestDefinition.RewardDefinition> selectedRewards = new ArrayList<>();
      List<QuestDefinition.TaskOfferDefinition> taskByLevel = filterTaskOffersByLevel(pool.taskOffers, Math.max(1, level - 3), level);
      List<QuestDefinition.RewardOfferDefinition> rewardByLevel = filterRewardOffersByLevel(pool.rewardOffers, 1, level);
      int taskIter = 0;

      for (int taskRemain = value; taskIter < 3; taskIter++) {
         List<QuestDefinition.TaskOfferDefinition> taskByValue = filterTaskOffersByValue(
            taskByLevel, (int)((double)value / (1.5 + (double)(2 * taskIter))), value / (1 + taskIter)
         );
         Optional<QuestDefinition.TaskOfferDefinition> selectedTask = selectTaskOffer(taskByValue);
         if (selectedTask.isPresent()) {
            selectedTasks.add(selectedTask.get().template);
            taskRemain -= selectedTask.get().value;
         }

         if ((double)taskRemain / (double)value < 0.2) {
            break;
         }
      }

      int rewardIter = 0;

      for (int rewardRemain = value; rewardIter < 3; rewardIter++) {
         List<QuestDefinition.RewardOfferDefinition> rewardByValue = filterRewardOffersByValue(
            rewardByLevel, (int)((double)value / (1.5 + (double)(2 * rewardIter))), value / (1 + rewardIter)
         );
         Optional<QuestDefinition.RewardOfferDefinition> selectedReward = selectRewardOffer(rewardByValue);
         if (selectedReward.isPresent()) {
            selectedRewards.add(selectedReward.get().template);
            rewardRemain -= selectedReward.get().value;
         }

         if ((double)rewardRemain / (double)value < 0.2) {
            break;
         }
      }

      return new QuestDefinition("legacy:" + poolId + ":" + value + ":" + level, selectedTasks, selectedRewards, true, new CompoundTag());
   }

   public QuestInstance generateOffer(
      String poolId, int value, int level, QuestSourceRef source, QuestInstantiationContext context, QuestProgressEngine progressEngine
   ) {
      return progressEngine.createOfferedInstance(this.generateDefinition(poolId, value, level), source, context);
   }

   public QuestDefinition createMiddlemanDefinition(
      String definitionId, long islandKey, String name1, String name2, double deltaFriendliness, int strength, int level
   ) {
      List<QuestDefinition.TaskDefinition> tasks = this.rollTaskDefinitions("taov_core:middleman", strength, level);
      List<QuestDefinition.RewardDefinition> rewards = List.of(
         LegacyQuestDefinitionFactory.fromMissionReward(
            definitionId + "/reward", IslandFriendlinessMissionReward.of(islandKey, name1, name2, deltaFriendliness)
         )
      );
      return new QuestDefinition(definitionId, tasks, rewards, true, new CompoundTag());
   }

   private static List<TaskEntry> resolveTaskEntries(String poolId) {
      List<TaskEntry> direct = TaskEntryJsonReloadListener.INSTANCE.get(poolId);
      if (!direct.isEmpty()) {
         return direct;
      } else {
         return poolId.endsWith(".json")
            ? TaskEntryJsonReloadListener.INSTANCE.get(poolId.substring(0, poolId.length() - 5))
            : TaskEntryJsonReloadListener.INSTANCE.get(poolId + ".json");
      }
   }

   private static List<RewardEntry> resolveRewardEntries(String poolId) {
      List<RewardEntry> direct = RewardEntryJsonReloadListener.INSTANCE.get(poolId);
      if (!direct.isEmpty()) {
         return direct;
      } else {
         return poolId.endsWith(".json")
            ? RewardEntryJsonReloadListener.INSTANCE.get(poolId.substring(0, poolId.length() - 5))
            : RewardEntryJsonReloadListener.INSTANCE.get(poolId + ".json");
      }
   }

   private static List<QuestDefinition.TaskOfferDefinition> filterTaskOffersByValue(
      List<QuestDefinition.TaskOfferDefinition> offers, int minValue, int maxValue
   ) {
      List<QuestDefinition.TaskOfferDefinition> filtered = new ArrayList<>();

      for (QuestDefinition.TaskOfferDefinition offer : offers) {
         if (offer.value >= minValue && offer.value <= maxValue) {
            filtered.add(offer);
         }
      }

      return filtered;
   }

   private static List<QuestDefinition.RewardOfferDefinition> filterRewardOffersByValue(
      List<QuestDefinition.RewardOfferDefinition> offers, int minValue, int maxValue
   ) {
      List<QuestDefinition.RewardOfferDefinition> filtered = new ArrayList<>();

      for (QuestDefinition.RewardOfferDefinition offer : offers) {
         if (offer.value >= minValue && offer.value <= maxValue) {
            filtered.add(offer);
         }
      }

      return filtered;
   }

   private static List<QuestDefinition.TaskOfferDefinition> filterTaskOffersByLevel(
      List<QuestDefinition.TaskOfferDefinition> offers, int minLevel, int maxLevel
   ) {
      List<QuestDefinition.TaskOfferDefinition> filtered = new ArrayList<>();

      for (QuestDefinition.TaskOfferDefinition offer : offers) {
         if (offer.requiredLevel >= minLevel && offer.requiredLevel <= maxLevel) {
            filtered.add(offer);
         }
      }

      return filtered;
   }

   private static List<QuestDefinition.RewardOfferDefinition> filterRewardOffersByLevel(
      List<QuestDefinition.RewardOfferDefinition> offers, int minLevel, int maxLevel
   ) {
      List<QuestDefinition.RewardOfferDefinition> filtered = new ArrayList<>();

      for (QuestDefinition.RewardOfferDefinition offer : offers) {
         if (offer.requiredLevel >= minLevel && offer.requiredLevel <= maxLevel) {
            filtered.add(offer);
         }
      }

      return filtered;
   }

   private static Optional<QuestDefinition.TaskOfferDefinition> selectTaskOffer(List<QuestDefinition.TaskOfferDefinition> offers) {
      if (offers.isEmpty()) {
         return Optional.empty();
      } else {
         int total = 0;

         for (QuestDefinition.TaskOfferDefinition offer : offers) {
            total += Math.max(1, offer.weight);
         }

         int roll = ThreadLocalRandom.current().nextInt(total);
         int acc = 0;

         for (QuestDefinition.TaskOfferDefinition offer : offers) {
            acc += Math.max(1, offer.weight);
            if (roll < acc) {
               return Optional.of(offer);
            }
         }

         return Optional.of(offers.get(offers.size() - 1));
      }
   }

   private static Optional<QuestDefinition.RewardOfferDefinition> selectRewardOffer(List<QuestDefinition.RewardOfferDefinition> offers) {
      if (offers.isEmpty()) {
         return Optional.empty();
      } else {
         int total = 0;

         for (QuestDefinition.RewardOfferDefinition offer : offers) {
            total += Math.max(1, offer.weight);
         }

         int roll = ThreadLocalRandom.current().nextInt(total);
         int acc = 0;

         for (QuestDefinition.RewardOfferDefinition offer : offers) {
            acc += Math.max(1, offer.weight);
            if (roll < acc) {
               return Optional.of(offer);
            }
         }

         return Optional.of(offers.get(offers.size() - 1));
      }
   }
}
