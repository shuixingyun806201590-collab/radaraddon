package com.verr1.taov.experimental_quest.storage;

import com.verr1.taov.experimental_quest.instance.QuestInstance;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class InMemoryQuestRepository implements QuestRepository {
   private final Map<String, List<QuestInstance>> questsByOwner = new HashMap<>();

   @Override
   public List<QuestInstance> getQuests(String ownerKey) {
      return this.questsByOwner.computeIfAbsent(ownerKey, key -> new ArrayList<>());
   }

   @Override
   public void saveQuest(QuestInstance instance) {
      List<QuestInstance> quests = this.getQuests(instance.owner.ownerKey());

      for (int i = 0; i < quests.size(); i++) {
         if (quests.get(i).instanceId.equals(instance.instanceId)) {
            quests.set(i, instance);
            return;
         }
      }

      quests.add(instance);
   }

   @Override
   public Optional<QuestInstance> findQuest(String ownerKey, String instanceId) {
      return this.getQuests(ownerKey).stream().filter(quest -> quest.instanceId.equals(instanceId)).findFirst();
   }

   @Override
   public void removeQuest(String ownerKey, String instanceId) {
      this.getQuests(ownerKey).removeIf(quest -> quest.instanceId.equals(instanceId));
   }
}
