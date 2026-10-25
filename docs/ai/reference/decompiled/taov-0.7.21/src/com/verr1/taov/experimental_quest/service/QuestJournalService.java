package com.verr1.taov.experimental_quest.service;

import com.verr1.taov.experimental_quest.api.QuestOwnerRef;
import com.verr1.taov.experimental_quest.event.QuestEvent;
import com.verr1.taov.experimental_quest.instance.QuestInstance;
import com.verr1.taov.experimental_quest.storage.QuestRepository;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;

public final class QuestJournalService {
   private final QuestRepository repository;
   private final QuestProgressEngine progressEngine;
   private final QuestRewardService rewardService;

   public QuestJournalService(QuestRepository repository, QuestProgressEngine progressEngine, QuestRewardService rewardService) {
      this.repository = repository;
      this.progressEngine = progressEngine;
      this.rewardService = rewardService;
   }

   public QuestInstance acceptQuest(String ownerKey, QuestInstance offer) {
      QuestInstance accepted = this.progressEngine.activateOffer(offer, QuestOwnerRef.of(ownerKey));
      this.repository.saveQuest(accepted);
      return accepted;
   }

   public List<QuestInstance> getQuests(String ownerKey) {
      return this.repository.getQuests(ownerKey);
   }

   public boolean dispatchEvent(String ownerKey, QuestEvent event) {
      boolean changed = false;

      for (QuestInstance quest : this.repository.getQuests(ownerKey)) {
         changed |= this.progressEngine.applyEvent(quest, event);
      }

      return changed;
   }

   public QuestRewardService.RewardClaimResult claimCompletedQuest(String ownerKey, String instanceId, ServerPlayer claimant) {
      Optional<QuestInstance> quest = this.repository.findQuest(ownerKey, instanceId);
      if (quest.isEmpty()) {
         return QuestRewardService.RewardClaimResult.failure("Quest not found.");
      } else {
         QuestRewardService.RewardClaimResult result = this.rewardService.claim(quest.get(), claimant.m_284548_(), claimant);
         if (result.success()) {
            this.repository.removeQuest(ownerKey, instanceId);
         }

         return result;
      }
   }
}
