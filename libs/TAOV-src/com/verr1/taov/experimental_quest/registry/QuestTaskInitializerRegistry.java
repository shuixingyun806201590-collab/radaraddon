package com.verr1.taov.experimental_quest.registry;

import com.verr1.taov.experimental_quest.api.QuestInstantiationContext;
import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import com.verr1.taov.experimental_quest.instance.QuestInstance;
import java.util.HashMap;
import java.util.Map;

public final class QuestTaskInitializerRegistry {
   private final Map<String, QuestTaskInitializerRegistry.QuestTaskInitializer> initializers = new HashMap<>();

   public void register(QuestTaskInitializerRegistry.QuestTaskInitializer initializer) {
      this.initializers.put(initializer.typeId(), initializer);
   }

   public QuestTaskInitializerRegistry.QuestTaskInitializer get(String typeId) {
      return this.initializers.get(typeId);
   }

   public interface QuestTaskInitializer {
      String typeId();

      void initialize(QuestDefinition.TaskDefinition var1, QuestInstance.TaskState var2, QuestInstantiationContext var3);
   }
}
