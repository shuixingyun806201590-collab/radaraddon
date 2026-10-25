package com.verr1.taov.experimental_quest.service;

import com.verr1.taov.experimental_quest.api.QuestInstantiationContext;
import com.verr1.taov.experimental_quest.api.QuestOwnerRef;
import com.verr1.taov.experimental_quest.api.QuestSourceRef;
import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import com.verr1.taov.experimental_quest.instance.QuestInstance;

public final class QuestBoardService {
   private final QuestProgressEngine progressEngine;

   public QuestBoardService(QuestProgressEngine progressEngine) {
      this.progressEngine = progressEngine;
   }

   public QuestInstance createOffer(QuestDefinition definition, QuestSourceRef source, QuestInstantiationContext context) {
      return this.progressEngine.createOfferedInstance(definition, source, context);
   }

   public QuestInstance claimOffer(QuestInstance offer, QuestOwnerRef owner) {
      return this.progressEngine.activateOffer(offer, owner);
   }
}
