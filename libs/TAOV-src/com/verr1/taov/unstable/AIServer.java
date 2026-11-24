package com.verr1.taov.unstable;

import com.verr1.taov.experimental_ai.config.AIServerAirConfigs;
import com.verr1.taov.experimental_naval.config.AIServerNavalConfigs;
import com.verr1.taov.unstable.data.schematic.AIServerSchematics;
import com.verr1.taov.unstable.management.AIPool;
import net.minecraft.server.MinecraftServer;

public class AIServer {
   public static final AIServerSchematics SCHEMATICS_MANAGER = new AIServerSchematics();
   public static final AIServerAirConfigs AIR_CONFIGS = new AIServerAirConfigs();
   public static final AIServerNavalConfigs NAVAL_CONFIGS = new AIServerNavalConfigs();
   public static AIPool MANAGER;

   public static void init(MinecraftServer server) {
      SCHEMATICS_MANAGER.loadSchematics(server);
      AIR_CONFIGS.loadConfigs(server);
      NAVAL_CONFIGS.loadConfigs(server);
      MANAGER = AIPool.load(server);
   }
}
