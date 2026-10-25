package com.verr1.taov.experimental_quest.definition;

import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;

public final class QuestDefinition {
   public final String definitionId;
   public final List<QuestDefinition.TaskDefinition> tasks;
   public final List<QuestDefinition.RewardDefinition> rewards;
   public final boolean cancelable;
   public final CompoundTag metadata;

   public QuestDefinition(
      String definitionId, List<QuestDefinition.TaskDefinition> tasks, List<QuestDefinition.RewardDefinition> rewards, boolean cancelable, CompoundTag metadata
   ) {
      this.definitionId = definitionId;
      this.tasks = List.copyOf(tasks == null ? List.of() : tasks);
      this.rewards = List.copyOf(rewards == null ? List.of() : rewards);
      this.cancelable = cancelable;
      this.metadata = copyTag(metadata);
   }

   private static CompoundTag copyTag(CompoundTag tag) {
      return tag == null ? new CompoundTag() : tag.m_6426_();
   }

   public static final class ConditionDefinition {
      public final String conditionId;
      public final String typeId;
      public final CompoundTag params;
      public final List<QuestDefinition.ConditionDefinition> children;

      public ConditionDefinition(String conditionId, String typeId, CompoundTag params, List<QuestDefinition.ConditionDefinition> children) {
         this.conditionId = conditionId;
         this.typeId = typeId;
         this.params = QuestDefinition.copyTag(params);
         this.children = List.copyOf(children == null ? List.of() : children);
      }
   }

   public static final class InitializerDefinition {
      public final String typeId;
      public final CompoundTag params;

      public InitializerDefinition(String typeId, CompoundTag params) {
         this.typeId = typeId;
         this.params = QuestDefinition.copyTag(params);
      }
   }

   public static final class PoolDefinition {
      public final String poolId;
      public final List<QuestDefinition.TaskOfferDefinition> taskOffers;
      public final List<QuestDefinition.RewardOfferDefinition> rewardOffers;

      public PoolDefinition(String poolId, List<QuestDefinition.TaskOfferDefinition> taskOffers, List<QuestDefinition.RewardOfferDefinition> rewardOffers) {
         this.poolId = poolId;
         this.taskOffers = List.copyOf(taskOffers == null ? List.of() : taskOffers);
         this.rewardOffers = List.copyOf(rewardOffers == null ? List.of() : rewardOffers);
      }
   }

   public static final class RewardActionDefinition {
      public final String actionId;
      public final String typeId;
      public final CompoundTag params;

      public RewardActionDefinition(String actionId, String typeId, CompoundTag params) {
         this.actionId = actionId;
         this.typeId = typeId;
         this.params = QuestDefinition.copyTag(params);
      }
   }

   public static final class RewardDefinition {
      public final String rewardId;
      public final List<QuestDefinition.RewardActionDefinition> actions;
      public final CompoundTag metadata;

      public RewardDefinition(String rewardId, List<QuestDefinition.RewardActionDefinition> actions, CompoundTag metadata) {
         this.rewardId = rewardId;
         this.actions = List.copyOf(actions == null ? List.of() : actions);
         this.metadata = QuestDefinition.copyTag(metadata);
      }
   }

   public static final class RewardOfferDefinition {
      public final String offerId;
      public final QuestDefinition.RewardDefinition template;
      public final int value;
      public final int weight;
      public final int requiredLevel;
      public final Set<String> tags;

      public RewardOfferDefinition(String offerId, QuestDefinition.RewardDefinition template, int value, int weight, int requiredLevel, Set<String> tags) {
         this.offerId = offerId;
         this.template = template;
         this.value = value;
         this.weight = weight;
         this.requiredLevel = requiredLevel;
         this.tags = Set.copyOf(tags == null ? Set.of() : tags);
      }
   }

   public static final class TaskDefinition {
      public final String taskId;
      public final QuestDefinition.ConditionDefinition rootCondition;
      public final QuestDefinition.InitializerDefinition initializer;
      public final CompoundTag initialBindings;
      public final CompoundTag metadata;

      public TaskDefinition(
         String taskId,
         QuestDefinition.ConditionDefinition rootCondition,
         QuestDefinition.InitializerDefinition initializer,
         CompoundTag initialBindings,
         CompoundTag metadata
      ) {
         this.taskId = taskId;
         this.rootCondition = rootCondition;
         this.initializer = initializer;
         this.initialBindings = QuestDefinition.copyTag(initialBindings);
         this.metadata = QuestDefinition.copyTag(metadata);
      }
   }

   public static final class TaskOfferDefinition {
      public final String offerId;
      public final QuestDefinition.TaskDefinition template;
      public final int value;
      public final int weight;
      public final int requiredLevel;
      public final Set<String> tags;

      public TaskOfferDefinition(String offerId, QuestDefinition.TaskDefinition template, int value, int weight, int requiredLevel, Set<String> tags) {
         this.offerId = offerId;
         this.template = template;
         this.value = value;
         this.weight = weight;
         this.requiredLevel = requiredLevel;
         this.tags = Set.copyOf(tags == null ? Set.of() : tags);
      }
   }
}
