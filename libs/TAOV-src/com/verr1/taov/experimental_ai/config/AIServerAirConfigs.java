package com.verr1.taov.experimental_ai.config;

import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeRegistry;
import java.util.Map;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;

public class AIServerAirConfigs {
   public static final String AI_CONFIG_FOLDER = "ai_config/air";
   private final AIServerTreeConfigs delegate = new AIServerTreeConfigs(
      "air", () -> AirBehaviorTreeRegistry.view().keySet(), AirConfigTemplates::defaultProfile, AirConfigTemplates::defaultSchema
   );

   public synchronized void reload() {
      this.delegate.reload();
   }

   public synchronized void reload(MinecraftServer server) {
      this.delegate.reload(server);
   }

   public synchronized void loadConfigs(MinecraftServer server) {
      this.delegate.loadConfigs(server);
   }

   public synchronized Optional<AirPersistedConfig> getLoaded(String treeTypeId) {
      return this.delegate.getLoaded(treeTypeId);
   }

   public synchronized Optional<AirTreeConfig> configFor(String treeTypeId) {
      return this.delegate.configFor(treeTypeId);
   }

   public synchronized Map<String, AirPersistedConfig> view() {
      return this.delegate.view();
   }

   public synchronized long revision() {
      return this.delegate.revision();
   }

   public synchronized int loadedCount() {
      return this.delegate.loadedCount();
   }
}
