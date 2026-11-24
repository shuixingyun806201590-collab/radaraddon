package com.verr1.taov.experimental_quest.legacy;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.experimental_quest.api.QuestInstantiationContext;
import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import com.verr1.taov.experimental_quest.event.QuestEvents;
import com.verr1.taov.experimental_quest.instance.QuestInstance;
import com.verr1.taov.experimental_quest.registry.QuestConditionEvaluatorRegistry;
import com.verr1.taov.experimental_quest.registry.QuestRewardActionExecutorRegistry;
import com.verr1.taov.experimental_quest.registry.QuestTaskInitializerRegistry;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovSerializers;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class LegacyQuestBootstrap {
   private LegacyQuestBootstrap() {
   }

   public static void install(
      QuestConditionEvaluatorRegistry conditionRegistry, QuestRewardActionExecutorRegistry rewardRegistry, QuestTaskInitializerRegistry initializerRegistry
   ) {
      registerInitializers(initializerRegistry);
      registerConditionEvaluators(conditionRegistry);
      registerRewardExecutors(rewardRegistry);
   }

   private static void registerInitializers(QuestTaskInitializerRegistry registry) {
      registry.register(
         new QuestTaskInitializerRegistry.QuestTaskInitializer() {
            @Override
            public String typeId() {
               return "taov_core:legacy_bind_nearby_island";
            }

            @Override
            public void initialize(QuestDefinition.TaskDefinition definition, QuestInstance.TaskState taskState, QuestInstantiationContext context) {
               if (!taskState.bindings.m_128441_("islandKey")) {
                  int range = definition.initializer.params.m_128451_("range");
                  List<TaovIslandStatsData> islandList = TaovMathUtils.sampleWithoutReplacement(
                     TaovIslandUtils.getIslandInRange(context.level(), context.anchorPos(), range), 1
                  );
                  if (!islandList.isEmpty()) {
                     TaovIslandStatsData island = islandList.get(0);
                     taskState.bindings.m_128356_("islandKey", island.pos.m_121878_());
                     taskState.bindings.m_128359_("name1", island.name);
                     taskState.bindings.m_128359_("name2", island.second_name);
                  }
               }
            }
         }
      );
   }

   private static void registerConditionEvaluators(QuestConditionEvaluatorRegistry registry) {
      registry.register(
         new QuestConditionEvaluatorRegistry.QuestConditionEvaluator() {
            @Override
            public String typeId() {
               return "taov_core:legacy_destroy_ships";
            }

            @Override
            public QuestConditionEvaluatorRegistry.ConditionUpdate evaluate(
               QuestConditionEvaluatorRegistry.ConditionContext context,
               QuestDefinition.ConditionDefinition definition,
               QuestInstance.TaskState taskState,
               QuestInstance.ConditionState state
            ) {
               if (context.event() instanceof QuestEvents.VehicleDestroyedEvent event) {
                  AIVehicleBlackboard var8 = event.blackboard();
                  if (!"taov_core:ship".equals(var8.type)) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if (event.destroyType() != AIDestroyType.NO_MASS) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if ((double)var8.strength < definition.params.m_128459_("requiredStrength")) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else {
                     int destroyDone = state.memory.m_128451_("destroyDone") + 1;
                     state.memory.m_128405_("destroyDone", destroyDone);
                     return LegacyQuestBootstrap.updateDestroyCount(definition, var8, destroyDone);
                  }
               } else {
                  return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
               }
            }
         }
      );
      registry.register(
         new QuestConditionEvaluatorRegistry.QuestConditionEvaluator() {
            @Override
            public String typeId() {
               return "taov_core:legacy_damage_ships";
            }

            @Override
            public QuestConditionEvaluatorRegistry.ConditionUpdate evaluate(
               QuestConditionEvaluatorRegistry.ConditionContext context,
               QuestDefinition.ConditionDefinition definition,
               QuestInstance.TaskState taskState,
               QuestInstance.ConditionState state
            ) {
               if (context.event() instanceof QuestEvents.DamageRecordedEvent event) {
                  double var9 = state.memory.m_128459_("damageDone") + (double)event.damage();
                  state.memory.m_128347_("damageDone", var9);
                  CompoundTag evidence = new CompoundTag();
                  evidence.m_128359_("eventType", event.typeId());
                  evidence.m_128347_("damageDone", var9);
                  evidence.m_128347_("damageRequired", definition.params.m_128459_("damageRequired"));
                  return new QuestConditionEvaluatorRegistry.ConditionUpdate(true, var9 >= definition.params.m_128459_("damageRequired"), evidence);
               } else {
                  return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
               }
            }
         }
      );
      registry.register(
         new QuestConditionEvaluatorRegistry.QuestConditionEvaluator() {
            @Override
            public String typeId() {
               return "taov_core:legacy_destroy_aircraft";
            }

            @Override
            public QuestConditionEvaluatorRegistry.ConditionUpdate evaluate(
               QuestConditionEvaluatorRegistry.ConditionContext context,
               QuestDefinition.ConditionDefinition definition,
               QuestInstance.TaskState taskState,
               QuestInstance.ConditionState state
            ) {
               if (!(context.event() instanceof QuestEvents.VehicleDestroyedEvent event)) {
                  return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
               } else {
                  AIVehicleBlackboard var12 = event.blackboard();
                  if (!"taov_core:aircraft".equals(var12.type)) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if (event.destroyType() != AIDestroyType.NO_MASS) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else {
                     int destroyDone = state.memory.m_128451_("destroyDone") + 1;
                     double accumulatedStrength = state.memory.m_128459_("accumulatedStrength") + (double)var12.strength;
                     state.memory.m_128405_("destroyDone", destroyDone);
                     state.memory.m_128347_("accumulatedStrength", accumulatedStrength);
                     CompoundTag evidence = LegacyQuestBootstrap.createDestroyEvidence(var12, destroyDone);
                     evidence.m_128347_("accumulatedStrength", accumulatedStrength);
                     boolean completed = destroyDone >= definition.params.m_128451_("destroyRequired")
                        && accumulatedStrength / (double)destroyDone >= definition.params.m_128459_("requiredStrength");
                     return new QuestConditionEvaluatorRegistry.ConditionUpdate(true, completed, evidence);
                  }
               }
            }
         }
      );
      registry.register(
         new QuestConditionEvaluatorRegistry.QuestConditionEvaluator() {
            @Override
            public String typeId() {
               return "taov_core:legacy_destroy_specific_ships";
            }

            @Override
            public QuestConditionEvaluatorRegistry.ConditionUpdate evaluate(
               QuestConditionEvaluatorRegistry.ConditionContext context,
               QuestDefinition.ConditionDefinition definition,
               QuestInstance.TaskState taskState,
               QuestInstance.ConditionState state
            ) {
               if (context.event() instanceof QuestEvents.VehicleDestroyedEvent event) {
                  AIVehicleBlackboard var8 = event.blackboard();
                  if (!"taov_core:ship".equals(var8.type)) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if (event.destroyType() != AIDestroyType.NO_MASS) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if (!definition.params.m_128461_("namespace").equals(var8.namespace)) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if (!definition.params.m_128461_("name").equals(var8.name)) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else {
                     int destroyDone = state.memory.m_128451_("destroyDone") + 1;
                     state.memory.m_128405_("destroyDone", destroyDone);
                     return LegacyQuestBootstrap.updateDestroyCount(definition, var8, destroyDone);
                  }
               } else {
                  return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
               }
            }
         }
      );
      registry.register(
         new QuestConditionEvaluatorRegistry.QuestConditionEvaluator() {
            @Override
            public String typeId() {
               return "taov_core:legacy_destroy_ships_around_island";
            }

            @Override
            public QuestConditionEvaluatorRegistry.ConditionUpdate evaluate(
               QuestConditionEvaluatorRegistry.ConditionContext context,
               QuestDefinition.ConditionDefinition definition,
               QuestInstance.TaskState taskState,
               QuestInstance.ConditionState state
            ) {
               if (context.event() instanceof QuestEvents.VehicleDestroyedEvent event) {
                  AIVehicleBlackboard blackboard = event.blackboard();
                  if (!blackboard.hasBelonging) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if (!"taov_core:ship".equals(blackboard.type)) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if (event.destroyType() != AIDestroyType.NO_MASS) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if (blackboard.belongs != taskState.bindings.m_128454_("islandKey")) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else if ((double)blackboard.strength < definition.params.m_128459_("requiredStrength")) {
                     return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
                  } else {
                     int destroyDone = state.memory.m_128451_("destroyDone") + 1;
                     state.memory.m_128405_("destroyDone", destroyDone);
                     return LegacyQuestBootstrap.updateDestroyCount(definition, blackboard, destroyDone);
                  }
               } else {
                  return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
               }
            }
         }
      );
      registry.register(
         new QuestConditionEvaluatorRegistry.QuestConditionEvaluator() {
            @Override
            public String typeId() {
               return "taov_core:legacy_island_trade";
            }

            @Override
            public QuestConditionEvaluatorRegistry.ConditionUpdate evaluate(
               QuestConditionEvaluatorRegistry.ConditionContext context,
               QuestDefinition.ConditionDefinition definition,
               QuestInstance.TaskState taskState,
               QuestInstance.ConditionState state
            ) {
               return LegacyQuestBootstrap.updateTradeLikeCondition(context, definition, taskState, state);
            }
         }
      );
      registry.register(
         new QuestConditionEvaluatorRegistry.QuestConditionEvaluator() {
            @Override
            public String typeId() {
               return "taov_core:legacy_island_delivery";
            }

            @Override
            public QuestConditionEvaluatorRegistry.ConditionUpdate evaluate(
               QuestConditionEvaluatorRegistry.ConditionContext context,
               QuestDefinition.ConditionDefinition definition,
               QuestInstance.TaskState taskState,
               QuestInstance.ConditionState state
            ) {
               return LegacyQuestBootstrap.updateTradeLikeCondition(context, definition, taskState, state);
            }
         }
      );
   }

   private static void registerRewardExecutors(QuestRewardActionExecutorRegistry registry) {
      registry.register(
         new QuestRewardActionExecutorRegistry.QuestRewardActionExecutor() {
            @Override
            public String typeId() {
               return "taov_core:legacy_give_item_stacks";
            }

            @Override
            public QuestRewardActionExecutorRegistry.ActionResult execute(
               QuestDefinition.RewardActionDefinition action, QuestRewardActionExecutorRegistry.ActionContext context
            ) {
               List<ItemStack> stacks = (List<ItemStack>)SerializeUtils.ofList(TaovSerializers.ITEM_STACK).deserialize(action.params.m_128469_("stacks"));
               TaovTeamVaultStorage storage = TaovTeamVaultStorage.get(context.level());
               TaovTeamVaultData vaultData = storage.getOrCreate(context.ownerKey());
               vaultData.stacks.addAll(stacks);
               storage.m_77762_();
               return QuestRewardActionExecutorRegistry.ActionResult.ok();
            }
         }
      );
      registry.register(
         new QuestRewardActionExecutorRegistry.QuestRewardActionExecutor() {
            @Override
            public String typeId() {
               return "taov_core:legacy_add_experience";
            }

            @Override
            public QuestRewardActionExecutorRegistry.ActionResult execute(
               QuestDefinition.RewardActionDefinition action, QuestRewardActionExecutorRegistry.ActionContext context
            ) {
               TaovTeamUtils.addExpForUpgrade(context.ownerKey(), context.level(), (double)action.params.m_128451_("exp"));
               return QuestRewardActionExecutorRegistry.ActionResult.ok();
            }
         }
      );
      registry.register(
         new QuestRewardActionExecutorRegistry.QuestRewardActionExecutor() {
            @Override
            public String typeId() {
               return "taov_core:legacy_add_vault_money";
            }

            @Override
            public QuestRewardActionExecutorRegistry.ActionResult execute(
               QuestDefinition.RewardActionDefinition action, QuestRewardActionExecutorRegistry.ActionContext context
            ) {
               TaovTeamVaultStorage storage = TaovTeamVaultStorage.get(context.level());
               TaovTeamVaultData vaultData = storage.getOrCreate(context.ownerKey());
               vaultData.vault = vaultData.vault + action.params.m_128451_("money");
               storage.m_77762_();
               return QuestRewardActionExecutorRegistry.ActionResult.ok();
            }
         }
      );
      registry.register(
         new QuestRewardActionExecutorRegistry.QuestRewardActionExecutor() {
            @Override
            public String typeId() {
               return "taov_core:legacy_adjust_reputation";
            }

            @Override
            public QuestRewardActionExecutorRegistry.ActionResult execute(
               QuestDefinition.RewardActionDefinition action, QuestRewardActionExecutorRegistry.ActionContext context
            ) {
               TaovPlayerStatsStorage storage = TaovPlayerStatsStorage.get(context.level());
               TaovPlayerStatsData playerData = storage.getOrCreate(context.ownerKey());
               if (playerData.reputation < 1.5) {
                  playerData.reputation = playerData.reputation + action.params.m_128459_("addedReputation");
               }

               storage.m_77762_();
               return QuestRewardActionExecutorRegistry.ActionResult.ok();
            }
         }
      );
      registry.register(
         new QuestRewardActionExecutorRegistry.QuestRewardActionExecutor() {
            @Override
            public String typeId() {
               return "taov_core:legacy_adjust_island_friendliness";
            }

            @Override
            public QuestRewardActionExecutorRegistry.ActionResult execute(
               QuestDefinition.RewardActionDefinition action, QuestRewardActionExecutorRegistry.ActionContext context
            ) {
               long islandKey = action.params.m_128441_("islandKey") ? action.params.m_128454_("islandKey") : context.resolveLong("islandKey", 0L);
               TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(context.level());
               TaovIslandStatsData island = storage.get(islandKey);
               if (island != null) {
               }

               return QuestRewardActionExecutorRegistry.ActionResult.ok();
            }
         }
      );
   }

   private static QuestConditionEvaluatorRegistry.ConditionUpdate updateTradeLikeCondition(
      QuestConditionEvaluatorRegistry.ConditionContext context,
      QuestDefinition.ConditionDefinition definition,
      QuestInstance.TaskState taskState,
      QuestInstance.ConditionState state
   ) {
      if (context.event() instanceof QuestEvents.TradeCompletedEvent event) {
         if (!event.buying()) {
            return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
         } else if (event.islandKey() != taskState.bindings.m_128454_("islandKey")) {
            return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
         } else {
            ResourceLocation itemId = new ResourceLocation(definition.params.m_128461_("itemId"));
            if (BuiltInRegistries.f_257033_.m_7745_(itemId) != event.stack().m_41720_()) {
               return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
            } else {
               int currentCount = state.memory.m_128451_("currentCount") + event.count();
               state.memory.m_128405_("currentCount", currentCount);
               CompoundTag evidence = new CompoundTag();
               evidence.m_128359_("eventType", event.typeId());
               evidence.m_128359_("itemId", itemId.toString());
               evidence.m_128405_("currentCount", currentCount);
               evidence.m_128405_("requiredCount", definition.params.m_128451_("count"));
               evidence.m_128356_("islandKey", event.islandKey());
               return new QuestConditionEvaluatorRegistry.ConditionUpdate(true, currentCount >= definition.params.m_128451_("count"), evidence);
            }
         }
      } else {
         return QuestConditionEvaluatorRegistry.ConditionUpdate.unchanged();
      }
   }

   private static QuestConditionEvaluatorRegistry.ConditionUpdate updateDestroyCount(
      QuestDefinition.ConditionDefinition definition, AIVehicleBlackboard blackboard, int destroyDone
   ) {
      return new QuestConditionEvaluatorRegistry.ConditionUpdate(
         true, destroyDone >= definition.params.m_128451_("destroyRequired"), createDestroyEvidence(blackboard, destroyDone)
      );
   }

   private static CompoundTag createDestroyEvidence(AIVehicleBlackboard blackboard, int destroyDone) {
      CompoundTag evidence = new CompoundTag();
      evidence.m_128405_("destroyDone", destroyDone);
      evidence.m_128359_("namespace", blackboard.namespace);
      evidence.m_128359_("name", blackboard.name);
      evidence.m_128347_("strength", (double)blackboard.strength);
      if (blackboard.hasBelonging) {
         evidence.m_128356_("belongs", blackboard.belongs);
      }

      return evidence;
   }
}
