package com.verr1.taov.experimental_quest.legacy;

import com.verr1.taov.experimental_quest.registry.QuestConditionEvaluatorRegistry;
import com.verr1.taov.experimental_quest.registry.QuestRewardActionExecutorRegistry;
import com.verr1.taov.experimental_quest.registry.QuestTaskInitializerRegistry;
import com.verr1.taov.experimental_quest.service.QuestBoardService;
import com.verr1.taov.experimental_quest.service.QuestJournalService;
import com.verr1.taov.experimental_quest.service.QuestProgressEngine;
import com.verr1.taov.experimental_quest.service.QuestRewardService;
import com.verr1.taov.experimental_quest.storage.InMemoryQuestRepository;
import com.verr1.taov.experimental_quest.storage.QuestRepository;

public final class LegacyQuestRuntime {
   public final QuestConditionEvaluatorRegistry conditionRegistry = new QuestConditionEvaluatorRegistry();
   public final QuestRewardActionExecutorRegistry rewardRegistry = new QuestRewardActionExecutorRegistry();
   public final QuestTaskInitializerRegistry initializerRegistry = new QuestTaskInitializerRegistry();
   public final QuestProgressEngine progressEngine;
   public final QuestRewardService rewardService;
   public final QuestBoardService boardService;
   public final QuestJournalService journalService;
   public final QuestRepository repository;
   public final LegacyQuestGenerator generator;

   private LegacyQuestRuntime() {
      LegacyQuestBootstrap.install(this.conditionRegistry, this.rewardRegistry, this.initializerRegistry);
      this.progressEngine = new QuestProgressEngine(this.conditionRegistry, this.initializerRegistry);
      this.rewardService = new QuestRewardService(this.rewardRegistry);
      this.boardService = new QuestBoardService(this.progressEngine);
      this.repository = new InMemoryQuestRepository();
      this.journalService = new QuestJournalService(this.repository, this.progressEngine, this.rewardService);
      this.generator = new LegacyQuestGenerator();
   }

   public static LegacyQuestRuntime create() {
      return new LegacyQuestRuntime();
   }
}
