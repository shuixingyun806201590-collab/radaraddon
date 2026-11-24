package com.verr1.taov.experimental_quest.event;

import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

public final class QuestEvents {
   public static final String VEHICLE_DESTROYED = "experimental_quest:vehicle_destroyed";
   public static final String DAMAGE_RECORDED = "experimental_quest:damage_recorded";
   public static final String TRADE_COMPLETED = "experimental_quest:trade_completed";

   private QuestEvents() {
   }

   public static record DamageRecordedEvent(ServerLevel level, int damage) implements QuestEvent {
      @Override
      public String typeId() {
         return "experimental_quest:damage_recorded";
      }
   }

   public static record TradeCompletedEvent(ServerLevel level, ItemStack stack, int count, long islandKey, boolean buying) implements QuestEvent {
      @Override
      public String typeId() {
         return "experimental_quest:trade_completed";
      }
   }

   public static record VehicleDestroyedEvent(ServerLevel level, AIVehicleBlackboard blackboard, AIDestroyType destroyType) implements QuestEvent {
      @Override
      public String typeId() {
         return "experimental_quest:vehicle_destroyed";
      }
   }
}
