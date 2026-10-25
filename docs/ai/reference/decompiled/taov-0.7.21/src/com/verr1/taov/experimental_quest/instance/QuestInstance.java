package com.verr1.taov.experimental_quest.instance;

import com.verr1.taov.experimental_quest.api.QuestOwnerRef;
import com.verr1.taov.experimental_quest.api.QuestSourceRef;
import com.verr1.taov.experimental_quest.api.QuestStatus;
import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public final class QuestInstance {
   public final String instanceId;
   public final String definitionId;
   public final QuestSourceRef source;
   public QuestOwnerRef owner;
   public QuestStatus status;
   public final boolean cancelable;
   public final List<QuestInstance.TaskState> taskStates;
   public final List<QuestDefinition.RewardDefinition> rewards;
   public final CompoundTag metadata;
   public QuestInstance.CompletionContext completionContext;
   public boolean rewardsClaimed;

   public QuestInstance(
      String instanceId,
      String definitionId,
      QuestSourceRef source,
      QuestOwnerRef owner,
      QuestStatus status,
      boolean cancelable,
      List<QuestInstance.TaskState> taskStates,
      List<QuestDefinition.RewardDefinition> rewards,
      CompoundTag metadata
   ) {
      this.instanceId = instanceId;
      this.definitionId = definitionId;
      this.source = source;
      this.owner = owner;
      this.status = status;
      this.cancelable = cancelable;
      this.taskStates = new ArrayList<>(taskStates == null ? List.of() : taskStates);
      this.rewards = List.copyOf(rewards == null ? List.of() : rewards);
      this.metadata = metadata == null ? new CompoundTag() : metadata.m_6426_();
   }

   public static QuestInstance offered(String instanceId, QuestDefinition definition, QuestSourceRef source, List<QuestInstance.TaskState> taskStates) {
      return new QuestInstance(
         instanceId,
         definition.definitionId,
         source,
         QuestOwnerRef.unassigned(),
         QuestStatus.OFFERED,
         definition.cancelable,
         taskStates,
         definition.rewards,
         definition.metadata
      );
   }

   public QuestInstance activate(QuestOwnerRef newOwner) {
      this.owner = newOwner;
      this.status = QuestStatus.ACTIVE;
      return this;
   }

   public boolean allTasksCompleted() {
      for (QuestInstance.TaskState taskState : this.taskStates) {
         if (!taskState.completed) {
            return false;
         }
      }

      return true;
   }

   public QuestInstance.CompletionContext buildCompletionContext(long completedAt) {
      CompoundTag variables = new CompoundTag();
      List<QuestInstance.TaskSnapshot> snapshots = new ArrayList<>();

      for (QuestInstance.TaskState taskState : this.taskStates) {
         mergeIfAbsent(variables, taskState.bindings);
         mergeIfAbsent(variables, taskState.rootConditionState.evidence);
         CompoundTag taskView = new CompoundTag();
         taskView.m_128365_("bindings", taskState.bindings.m_6426_());
         taskView.m_128365_("evidence", taskState.rootConditionState.evidence.m_6426_());
         variables.m_128365_("task." + taskState.taskId, taskView);
         snapshots.add(new QuestInstance.TaskSnapshot(taskState.taskId, taskState.bindings.m_6426_(), taskState.rootConditionState.evidence.m_6426_()));
      }

      return new QuestInstance.CompletionContext(this.instanceId, this.owner, this.source, completedAt, variables, snapshots);
   }

   private static void mergeIfAbsent(CompoundTag target, CompoundTag source) {
      for (String key : source.m_128431_()) {
         if (!target.m_128441_(key)) {
            target.m_128365_(key, source.m_128423_(key).m_6426_());
         }
      }
   }

   public static final class CompletionContext {
      public final String instanceId;
      public final QuestOwnerRef owner;
      public final QuestSourceRef source;
      public final long completedAt;
      public final CompoundTag variables;
      public final List<QuestInstance.TaskSnapshot> taskSnapshots;

      public CompletionContext(
         String instanceId, QuestOwnerRef owner, QuestSourceRef source, long completedAt, CompoundTag variables, List<QuestInstance.TaskSnapshot> taskSnapshots
      ) {
         this.instanceId = instanceId;
         this.owner = owner;
         this.source = source;
         this.completedAt = completedAt;
         this.variables = variables == null ? new CompoundTag() : variables.m_6426_();
         this.taskSnapshots = List.copyOf(taskSnapshots == null ? List.of() : taskSnapshots);
      }
   }

   public static final class ConditionState {
      public final String conditionId;
      public final String typeId;
      public final List<QuestInstance.ConditionState> children;
      public final CompoundTag memory;
      public CompoundTag evidence;
      public boolean completed;

      public ConditionState(
         String conditionId, String typeId, List<QuestInstance.ConditionState> children, CompoundTag memory, CompoundTag evidence, boolean completed
      ) {
         this.conditionId = conditionId;
         this.typeId = typeId;
         this.children = new ArrayList<>(children == null ? List.of() : children);
         this.memory = memory == null ? new CompoundTag() : memory.m_6426_();
         this.evidence = evidence == null ? new CompoundTag() : evidence.m_6426_();
         this.completed = completed;
      }

      public static QuestInstance.ConditionState fromDefinition(QuestDefinition.ConditionDefinition definition) {
         List<QuestInstance.ConditionState> childStates = new ArrayList<>();

         for (QuestDefinition.ConditionDefinition child : definition.children) {
            childStates.add(fromDefinition(child));
         }

         return new QuestInstance.ConditionState(definition.conditionId, definition.typeId, childStates, new CompoundTag(), new CompoundTag(), false);
      }
   }

   public static final class TaskSnapshot {
      public final String taskId;
      public final CompoundTag bindings;
      public final CompoundTag evidence;

      public TaskSnapshot(String taskId, CompoundTag bindings, CompoundTag evidence) {
         this.taskId = taskId;
         this.bindings = bindings == null ? new CompoundTag() : bindings.m_6426_();
         this.evidence = evidence == null ? new CompoundTag() : evidence.m_6426_();
      }
   }

   public static final class TaskState {
      public final String taskId;
      public final QuestDefinition.TaskDefinition definition;
      public final QuestInstance.ConditionState rootConditionState;
      public final CompoundTag bindings;
      public final CompoundTag metadata;
      public boolean completed;

      public TaskState(
         String taskId,
         QuestDefinition.TaskDefinition definition,
         QuestInstance.ConditionState rootConditionState,
         CompoundTag bindings,
         CompoundTag metadata,
         boolean completed
      ) {
         this.taskId = taskId;
         this.definition = definition;
         this.rootConditionState = rootConditionState;
         this.bindings = bindings == null ? new CompoundTag() : bindings.m_6426_();
         this.metadata = metadata == null ? new CompoundTag() : metadata.m_6426_();
         this.completed = completed;
      }

      public static QuestInstance.TaskState fromDefinition(QuestDefinition.TaskDefinition definition) {
         return new QuestInstance.TaskState(
            definition.taskId,
            definition,
            QuestInstance.ConditionState.fromDefinition(definition.rootCondition),
            definition.initialBindings,
            definition.metadata,
            false
         );
      }
   }
}
