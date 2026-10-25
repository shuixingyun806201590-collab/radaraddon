package com.verr1.taov.advancements;

import com.google.gson.JsonObject;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import java.util.Optional;
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.advancements.critereon.SerializationContext;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;

public class ShipDestroyedTrigger extends SimpleCriterionTrigger<ShipDestroyedTrigger.TriggerInstance> {
   public static final ResourceLocation ID = TaovMod.asResource("ship_destroyed");
   public static final ShipDestroyedTrigger INSTANCE = new ShipDestroyedTrigger();

   public ResourceLocation m_7295_() {
      return ID;
   }

   protected ShipDestroyedTrigger.TriggerInstance createInstance(JsonObject json, ContextAwarePredicate predicate, DeserializationContext ctx) {
      String namespace = GsonHelper.m_13851_(json, "namespace", null);
      String name = GsonHelper.m_13851_(json, "name", null);
      return new ShipDestroyedTrigger.TriggerInstance(predicate, namespace, name);
   }

   public void trigger(ServerPlayer player, AIVehicleBlackboard board) {
      this.m_66234_(player, inst -> inst.matches(board));
   }

   public void trigger(ServerLevel level, String teamKey, AIVehicleBlackboard board) {
      PlayerTeam team = level.m_6188_().m_83489_(teamKey);
      if (team != null) {
         List<String> playerNames = team.m_6809_().stream().toList();
         playerNames.forEach(playerName -> {
            Optional<ServerPlayer> poptx = TaovTeamUtils.getPlayerByName(playerName, level);
            if (poptx.isPresent()) {
               ServerPlayer px = poptx.get();
               this.m_66234_(px, inst -> inst.matches(board));
            }
         });
      } else {
         Optional<ServerPlayer> popt = TaovTeamUtils.getPlayerByUUID(teamKey, level);
         if (popt.isPresent()) {
            ServerPlayer p = popt.get();
            this.m_66234_(p, inst -> inst.matches(board));
         }
      }
   }

   public static class TriggerInstance extends AbstractCriterionTriggerInstance {
      @Nullable
      private final String namespace;
      @Nullable
      private final String name;

      public TriggerInstance(ContextAwarePredicate predicate, @Nullable String namespace, @Nullable String name) {
         super(ShipDestroyedTrigger.ID, predicate);
         this.namespace = namespace;
         this.name = name;
      }

      public boolean matches(AIVehicleBlackboard board) {
         if (board == null) {
            return false;
         } else {
            return this.namespace != null && !this.namespace.equals(board.namespace) ? false : this.name == null || this.name.equals(board.name);
         }
      }

      public JsonObject m_7683_(SerializationContext ctx) {
         JsonObject json = super.m_7683_(ctx);
         if (this.namespace != null) {
            json.addProperty("namespace", this.namespace);
         }

         if (this.name != null) {
            json.addProperty("name", this.name);
         }

         return json;
      }
   }
}
