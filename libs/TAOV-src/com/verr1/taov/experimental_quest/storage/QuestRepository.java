package com.verr1.taov.experimental_quest.storage;

import com.verr1.taov.experimental_quest.instance.QuestInstance;
import java.util.List;
import java.util.Optional;

public interface QuestRepository {
   List<QuestInstance> getQuests(String var1);

   void saveQuest(QuestInstance var1);

   Optional<QuestInstance> findQuest(String var1, String var2);

   void removeQuest(String var1, String var2);
}
