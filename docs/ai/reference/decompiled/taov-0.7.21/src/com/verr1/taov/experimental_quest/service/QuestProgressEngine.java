package com.verr1.taov.experimental_quest.service;

import com.verr1.taov.experimental_quest.api.QuestInstantiationContext;
import com.verr1.taov.experimental_quest.api.QuestOwnerRef;
import com.verr1.taov.experimental_quest.api.QuestSourceRef;
import com.verr1.taov.experimental_quest.api.QuestStatus;
import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import com.verr1.taov.experimental_quest.event.QuestEvent;
import com.verr1.taov.experimental_quest.instance.QuestInstance;
import com.verr1.taov.experimental_quest.registry.QuestConditionEvaluatorRegistry;
import com.verr1.taov.experimental_quest.registry.QuestTaskInitializerRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

public final class QuestProgressEngine {
   public static final String ALL_OF = "experimental_quest:all_of";
   public static final String ANY_OF = "experimental_quest:any_of";
   public static final String NOT = "experimental_quest:not";
   private final QuestConditionEvaluatorRegistry conditionRegistry;
   private final QuestTaskInitializerRegistry initializerRegistry;

   public QuestProgressEngine(QuestConditionEvaluatorRegistry conditionRegistry, QuestTaskInitializerRegistry initializerRegistry) {
      this.conditionRegistry = conditionRegistry;
      this.initializerRegistry = initializerRegistry;
   }

   public QuestInstance createOfferedInstance(QuestDefinition definition, QuestSourceRef source, QuestInstantiationContext context) {
      List<QuestInstance.TaskState> taskStates = new ArrayList<>();

      for (QuestDefinition.TaskDefinition taskDefinition : definition.tasks) {
         QuestInstance.TaskState taskState = QuestInstance.TaskState.fromDefinition(taskDefinition);
         if (taskDefinition.initializer != null) {
            QuestTaskInitializerRegistry.QuestTaskInitializer initializer = this.initializerRegistry.get(taskDefinition.initializer.typeId);
            if (initializer != null) {
               initializer.initialize(taskDefinition, taskState, context);
            }
         }

         taskStates.add(taskState);
      }

      return QuestInstance.offered(UUID.randomUUID().toString(), definition, source, taskStates);
   }

   public QuestInstance activateOffer(QuestInstance offered, QuestOwnerRef owner) {
      return offered.activate(owner);
   }

   public boolean applyEvent(QuestInstance instance, QuestEvent event) {
      if (instance.status != QuestStatus.ACTIVE) {
         return false;
      } else {
         boolean changed = false;

         for (QuestInstance.TaskState taskState : instance.taskStates) {
            if (!taskState.completed) {
               boolean taskChanged = this.evaluateCondition(
                  new QuestConditionEvaluatorRegistry.ConditionContext(event.level(), instance, event),
                  taskState.definition.rootCondition,
                  taskState,
                  taskState.rootConditionState
               );
               if (taskChanged) {
                  changed = true;
               }

               taskState.completed = taskState.rootConditionState.completed;
            }
         }

         if (instance.status == QuestStatus.ACTIVE && instance.allTasksCompleted()) {
            instance.status = QuestStatus.COMPLETABLE;
            instance.completionContext = instance.buildCompletionContext(event.level().m_46467_());
            changed = true;
         }

         return changed;
      }
   }

   private boolean evaluateCondition(
      QuestConditionEvaluatorRegistry.ConditionContext context,
      QuestDefinition.ConditionDefinition definition,
      QuestInstance.TaskState taskState,
      QuestInstance.ConditionState state
   ) {
      if (state.completed) {
         return false;
      } else if ("experimental_quest:all_of".equals(definition.typeId)) {
         boolean changed = false;
         boolean allCompleted = true;

         for (int i = 0; i < definition.children.size(); i++) {
            boolean childChanged = this.evaluateCondition(context, definition.children.get(i), taskState, state.children.get(i));
            changed |= childChanged;
            if (!state.children.get(i).completed) {
               allCompleted = false;
            }
         }

         if (allCompleted) {
            state.completed = true;
            state.evidence = new CompoundTag();
            state.evidence.m_128359_("type", "experimental_quest:all_of");
            return true;
         } else {
            return changed;
         }
      } else if ("experimental_quest:any_of".equals(definition.typeId)) {
         boolean changed = false;

         for (int ix = 0; ix < definition.children.size(); ix++) {
            boolean childChanged = this.evaluateCondition(context, definition.children.get(ix), taskState, state.children.get(ix));
            changed |= childChanged;
            if (state.children.get(ix).completed) {
               state.completed = true;
               state.evidence = state.children.get(ix).evidence.m_6426_();
               return true;
            }
         }

         return changed;
      } else if ("experimental_quest:not".equals(definition.typeId)) {
         if (definition.children.isEmpty()) {
            state.completed = true;
            state.evidence = new CompoundTag();
            state.evidence.m_128359_("type", "experimental_quest:not");
            return true;
         } else {
            boolean changed = this.evaluateCondition(context, definition.children.get(0), taskState, state.children.get(0));
            if (!state.children.get(0).completed) {
               state.completed = true;
               state.evidence = new CompoundTag();
               state.evidence.m_128359_("type", "experimental_quest:not");
               return true;
            } else {
               return changed;
            }
         }
      } else {
         QuestConditionEvaluatorRegistry.QuestConditionEvaluator evaluator = this.conditionRegistry.get(definition.typeId);
         if (evaluator == null) {
            return false;
         } else {
            QuestConditionEvaluatorRegistry.ConditionUpdate update = evaluator.evaluate(context, definition, taskState, state);
            if (update.changed()) {
               if (update.completed()) {
                  state.completed = true;
                  state.evidence = update.evidence() == null ? new CompoundTag() : update.evidence().m_6426_();
               }

               return true;
            } else {
               return false;
            }
         }
      }
   }
}
