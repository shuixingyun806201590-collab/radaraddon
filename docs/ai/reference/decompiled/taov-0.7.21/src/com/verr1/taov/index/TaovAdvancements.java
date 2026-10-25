package com.verr1.taov.index;

import com.verr1.taov.TaovMod;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.advancements.Advancement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;

public enum TaovAdvancements {
   ROOT("root"),
   ALLY("ally"),
   METROPOLITAN("metropolitan"),
   FORCED_METROPOLITAN("forced_metropolitan"),
   SALVAGE_TRADE("salvage_trade"),
   SALVAGE_TECH("salvage_tech"),
   DESTROY_SHIP("destroy_ship"),
   HIRE_ALLY("hire_ally"),
   ISLAND_TRADE_SELL("island_trade_sell"),
   ISLAND_TRADE_BUY("island_trade_buy"),
   STOP_SALVAGE("stop_salvage"),
   STOP_CONQUER("stop_conquer"),
   CONQUER_ISLAND("conquer_island"),
   WIN_BATTLE("win_battle"),
   UPGRADE_SAFESPOT("upgrade_saftspot"),
   LOSE_BATTLE("lose_battle"),
   TAG_SHIP("tag_ship"),
   SMALL_FACTION("small_faction"),
   MEDIUM_FACTION("medium_faction"),
   PATH_TO_EMPIRE("path_to_empire"),
   ONE_STEP_TO_HELL("one_step_to_hell"),
   BEYOND_THE_FATE("beyond_the_fate"),
   BEGGAR("beggar"),
   SET_HOME("set_home"),
   FORM_TEAM("form_team"),
   SALVAGE_RESOURCE("salvage_resource");

   public static final String CRITERION = "code_triggered";
   private static final Set<ResourceLocation> MISSING_WARNED = ConcurrentHashMap.newKeySet();
   private final ResourceLocation id;

   private TaovAdvancements(String path) {
      this.id = ResourceLocation.m_214293_("taov_core", path);
   }

   public ResourceLocation id() {
      return this.id;
   }

   public void award(ServerPlayer player) {
      Advancement advancement = this.resolve(player.f_8924_);
      if (advancement != null) {
         PlayerTeam team = player.m_284548_().m_6188_().m_83489_(TaovTeamUtils.getPlayerDataKey(player));
         if (team != null) {
            List<String> playerNames = team.m_6809_().stream().toList();
            playerNames.forEach(playerName -> {
               Optional<ServerPlayer> popt = TaovTeamUtils.getPlayerByName(playerName, player.m_284548_());
               if (popt.isPresent()) {
                  ServerPlayer p = popt.get();
                  p.m_8960_().m_135988_(advancement, "code_triggered");
               }
            });
         } else {
            player.m_8960_().m_135988_(advancement, "code_triggered");
         }
      }
   }

   public void award(ServerLevel level, String playerKey) {
      Advancement advancement = this.resolve(level.m_7654_());
      if (advancement != null) {
         PlayerTeam team = level.m_6188_().m_83489_(playerKey);
         if (team != null) {
            List<String> playerNames = team.m_6809_().stream().toList();
            playerNames.forEach(playerName -> {
               Optional<ServerPlayer> poptx = TaovTeamUtils.getPlayerByName(playerName, level);
               if (poptx.isPresent()) {
                  ServerPlayer px = poptx.get();
                  px.m_8960_().m_135988_(advancement, "code_triggered");
               }
            });
         } else {
            Optional<ServerPlayer> popt = TaovTeamUtils.getPlayerByUUID(playerKey, level);
            if (popt.isPresent()) {
               ServerPlayer p = popt.get();
               p.m_8960_().m_135988_(advancement, "code_triggered");
            }
         }
      }
   }

   public boolean isCompleted(ServerPlayer player) {
      Advancement advancement = this.resolve(player.f_8924_);
      return advancement != null && player.m_8960_().m_135996_(advancement).m_8193_();
   }

   @Nullable
   public Advancement resolve(MinecraftServer server) {
      Advancement advancement = server.m_129889_().m_136041_(this.id);
      if (advancement == null && MISSING_WARNED.add(this.id)) {
         TaovMod.LOGGER.warn("Advancement json missing for {}", this.id);
      }

      return advancement;
   }
}
