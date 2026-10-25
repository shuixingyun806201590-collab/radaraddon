package com.verr1.taov.experimental_quest.registry;

import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import com.verr1.taov.experimental_quest.event.QuestEvent;
import com.verr1.taov.experimental_quest.instance.QuestInstance;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

public final class QuestConditionEvaluatorRegistry {
   private final Map<String, QuestConditionEvaluatorRegistry.QuestConditionEvaluator> evaluators = new HashMap<>();

   public void register(QuestConditionEvaluatorRegistry.QuestConditionEvaluator evaluator) {
      this.evaluators.put(evaluator.typeId(), evaluator);
   }

   public QuestConditionEvaluatorRegistry.QuestConditionEvaluator get(String typeId) {
      return this.evaluators.get(typeId);
   }

   public static record ConditionContext(ServerLevel level, QuestInstance instance, QuestEvent event) {
   }

   public static record ConditionUpdate(boolean changed, boolean completed, CompoundTag evidence) {
      public static QuestConditionEvaluatorRegistry.ConditionUpdate unchanged() {
         return new QuestConditionEvaluatorRegistry.ConditionUpdate(false, false, new CompoundTag());
      }
   }

   public interface QuestConditionEvaluator {
      String typeId();

      QuestConditionEvaluatorRegistry.ConditionUpdate evaluate(
         QuestConditionEvaluatorRegistry.ConditionContext var1,
         QuestDefinition.ConditionDefinition var2,
         QuestInstance.TaskState var3,
         QuestInstance.ConditionState var4
      );
   }
}
