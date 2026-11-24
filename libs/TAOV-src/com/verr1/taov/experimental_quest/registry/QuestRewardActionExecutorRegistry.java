package com.verr1.taov.experimental_quest.registry;

import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import com.verr1.taov.experimental_quest.instance.QuestInstance;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class QuestRewardActionExecutorRegistry {
   private final Map<String, QuestRewardActionExecutorRegistry.QuestRewardActionExecutor> executors = new HashMap<>();

   public void register(QuestRewardActionExecutorRegistry.QuestRewardActionExecutor executor) {
      this.executors.put(executor.typeId(), executor);
   }

   public QuestRewardActionExecutorRegistry.QuestRewardActionExecutor get(String typeId) {
      return this.executors.get(typeId);
   }

   public static record ActionContext(ServerLevel level, ServerPlayer claimant, QuestInstance instance, QuestInstance.CompletionContext completionContext) {
      public String ownerKey() {
         return this.instance.owner.ownerKey();
      }

      public CompoundTag variables() {
         return this.completionContext.variables.m_6426_();
      }

      public List<QuestInstance.TaskSnapshot> taskSnapshots() {
         return this.completionContext.taskSnapshots;
      }

      public long resolveLong(String key, long fallback) {
         CompoundTag variables = this.completionContext.variables;
         return variables.m_128441_(key) ? variables.m_128454_(key) : fallback;
      }

      public int resolveInt(String key, int fallback) {
         CompoundTag variables = this.completionContext.variables;
         return variables.m_128441_(key) ? variables.m_128451_(key) : fallback;
      }

      public double resolveDouble(String key, double fallback) {
         CompoundTag variables = this.completionContext.variables;
         return variables.m_128441_(key) ? variables.m_128459_(key) : fallback;
      }

      public String resolveString(String key, String fallback) {
         CompoundTag variables = this.completionContext.variables;
         return variables.m_128441_(key) ? variables.m_128461_(key) : fallback;
      }
   }

   public static record ActionResult(boolean success, String message) {
      public static QuestRewardActionExecutorRegistry.ActionResult ok() {
         return new QuestRewardActionExecutorRegistry.ActionResult(true, "");
      }

      public static QuestRewardActionExecutorRegistry.ActionResult failure(String message) {
         return new QuestRewardActionExecutorRegistry.ActionResult(false, message);
      }
   }

   public interface QuestRewardActionExecutor {
      String typeId();

      QuestRewardActionExecutorRegistry.ActionResult execute(QuestDefinition.RewardActionDefinition var1, QuestRewardActionExecutorRegistry.ActionContext var2);
   }
}
