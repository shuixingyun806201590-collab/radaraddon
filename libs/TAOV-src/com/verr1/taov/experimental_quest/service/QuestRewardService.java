package com.verr1.taov.experimental_quest.service;

import com.verr1.taov.experimental_quest.api.QuestStatus;
import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import com.verr1.taov.experimental_quest.instance.QuestInstance;
import com.verr1.taov.experimental_quest.registry.QuestRewardActionExecutorRegistry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class QuestRewardService {
   private final QuestRewardActionExecutorRegistry rewardRegistry;

   public QuestRewardService(QuestRewardActionExecutorRegistry rewardRegistry) {
      this.rewardRegistry = rewardRegistry;
   }

   public QuestRewardService.RewardClaimResult claim(QuestInstance instance, ServerLevel level, ServerPlayer claimant) {
      if (instance.rewardsClaimed) {
         return QuestRewardService.RewardClaimResult.failure("Rewards have already been claimed.");
      } else if (instance.completionContext == null) {
         return QuestRewardService.RewardClaimResult.failure("Quest has no completion context.");
      } else if (instance.status != QuestStatus.COMPLETABLE && instance.status != QuestStatus.COMPLETED) {
         return QuestRewardService.RewardClaimResult.failure("Quest is not ready to claim.");
      } else {
         List<String> messages = new ArrayList<>();

         for (QuestDefinition.RewardDefinition reward : instance.rewards) {
            for (QuestDefinition.RewardActionDefinition action : reward.actions) {
               QuestRewardActionExecutorRegistry.QuestRewardActionExecutor executor = this.rewardRegistry.get(action.typeId);
               if (executor == null) {
                  return QuestRewardService.RewardClaimResult.failure("Missing reward executor for " + action.typeId);
               }

               QuestRewardActionExecutorRegistry.ActionResult result = executor.execute(
                  action, new QuestRewardActionExecutorRegistry.ActionContext(level, claimant, instance, instance.completionContext)
               );
               if (!result.success()) {
                  return QuestRewardService.RewardClaimResult.failure(result.message());
               }

               if (!result.message().isBlank()) {
                  messages.add(result.message());
               }
            }
         }

         instance.rewardsClaimed = true;
         instance.status = QuestStatus.COMPLETED;
         return new QuestRewardService.RewardClaimResult(true, messages);
      }
   }

   public static record RewardClaimResult(boolean success, List<String> messages) {
      public static QuestRewardService.RewardClaimResult failure(String message) {
         return new QuestRewardService.RewardClaimResult(false, List.of(message));
      }
   }
}
