package com.verr1.taov;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.ForgeConfigSpec.BooleanValue;
import net.minecraftforge.common.ForgeConfigSpec.Builder;
import net.minecraftforge.common.ForgeConfigSpec.DoubleValue;
import net.minecraftforge.common.ForgeConfigSpec.IntValue;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import net.minecraftforge.fml.event.config.ModConfigEvent;

@EventBusSubscriber(
   modid = "taov_core",
   bus = Bus.MOD
)
public class Config {
   private static final Builder BUILDER = new Builder();
   public static final BooleanValue SHOULD_GENERATE_AI = BUILDER.comment("ehh").define("shouldGenerateAI", true);
   public static final IntValue MAX_AI_COUNT = BUILDER.comment("ahh").defineInRange("maxAICount", 12, 1, Integer.MAX_VALUE);
   public static final IntValue PLAYERS_PER_AI = BUILDER.comment("ahh").defineInRange("PlayersPerAI", 2, 1, Integer.MAX_VALUE);
   public static final IntValue GENERATION_GAP = BUILDER.comment("ohh").defineInRange("generationGap", 1200, 200, Integer.MAX_VALUE);
   public static final IntValue GENERATION_DISTANCE = BUILDER.comment("emm").defineInRange("generationDistance", 180, 48, Integer.MAX_VALUE);
   public static final IntValue TRADE_REFRESH_PERIOD = BUILDER.comment("huh").defineInRange("tradeRefreshPeriod", 5, 1, Integer.MAX_VALUE);
   public static final IntValue WORLD_EVENT_REFRESH_PERIOD = BUILDER.comment("huh").defineInRange("worldEventRefreshPeriod", 3, 1, Integer.MAX_VALUE);
   public static final DoubleValue REPUTATION_THRESHOLD = BUILDER.comment("huh").defineInRange("reputationThreshold", 0.7, 0.5, 1.0);
   public static final DoubleValue INFAMOUS_RAID_CHANCE = BUILDER.comment("huh").defineInRange("infamousRaidChance", 0.4, 0.01, 1.0);
   public static final IntValue AIR_STRIKE_HEIGHT = BUILDER.comment("huh").defineInRange("airStrikeHeight", 110, 0, Integer.MAX_VALUE);
   public static final DoubleValue FLOATER_CONSTANT = BUILDER.comment("huh").defineInRange("floaterConstant", 3.7, 1.0, 20.0);
   public static final DoubleValue FLOATER_COEFFICIENT = BUILDER.comment("huh").defineInRange("floaterCoefficient", 31.0, 1.0, 500.0);
   public static final IntValue MAX_AI_NEARBY = BUILDER.comment("ahh").defineInRange("maxAINearby", 2, 1, Integer.MAX_VALUE);
   public static final DoubleValue RANDOM_EVENT_CHANCE = BUILDER.comment("huh").defineInRange("randomEventChance", 0.5, 0.0, 1.0);
   public static final BooleanValue AI_NO_COLLISION = BUILDER.comment("ehh").define("aiNoCollision", true);
   public static final IntValue ISLAND_SPAWN_PROTECTION_RANGE = BUILDER.comment("ahh").defineInRange("islandSpawnProtectionRange", 283, 200, Integer.MAX_VALUE);
   public static final DoubleValue ELITE_GENERATE_CHANCE = BUILDER.comment("huh").defineInRange("eliteGenerateChance", 0.33, 0.0, 1.0);
   public static final IntValue STATISTICS_REFRESH_PERIOD = BUILDER.comment("huh").defineInRange("statisticsRefreshPeriod", 5, 1, Integer.MAX_VALUE);
   public static final IntValue ISLAND_REFRESH_PERIOD = BUILDER.comment("huh").defineInRange("islandRefreshPeriod", 6000, 1, Integer.MAX_VALUE);
   public static final DoubleValue ISLAND_HOSTILE_THRESHOLD = BUILDER.comment("huh").defineInRange("islandHostileThreshold", 0.24, 0.0, 1.0);
   public static final IntValue MAX_MISSION_COUNT = BUILDER.comment("huh").defineInRange("maxMissionCount", 5, 1, 20);
   public static final BooleanValue STATIC_EVERYDAY = BUILDER.comment("ehh").define("staticEveryday", false);
   public static final DoubleValue GROUND_RESISTANCE_BUFF = BUILDER.comment("ehh").defineInRange("groundExplosionNerf", 12.0, 0.1, 10000.0);
   public static final IntValue MAX_TEAM_SHIPDOCK = BUILDER.comment("huh").defineInRange("maxTeamShipdock", 25, 1, 100);
   public static final IntValue MAX_FLEET = BUILDER.comment("huh").defineInRange("maxFleet", 12, 1, 100);
   public static final IntValue ISLAND_CRISIS_THRESHOLD = BUILDER.comment("huh").defineInRange("islandCrisisThreshold", 11, 1, 100);
   public static final BooleanValue METROPOLITAN_NO_WAR = BUILDER.comment("ehh").define("metropolitanNoWar", true);
   public static final BooleanValue USE_SCHEMATIC_DATA = BUILDER.comment("ehh").define("useSchematicData", true);
   public static final IntValue AI_CHIEFDOM_ISLAND_LIMIT = BUILDER.comment("huh").defineInRange("aiChiefdomIslandLimit", 6, 1, 100);
   public static final BooleanValue DO_PENDULUM = BUILDER.comment("ehh").define("doPendulum", true);
   static final ForgeConfigSpec SPEC = BUILDER.build();
   public static boolean ENABLE_SHIP_BLOCKING_EXPLOSION = true;
   public static boolean ENABLE_AVOID_SHOOTER = true;
   public static boolean ENABLE_CHUNK_TRACK_DEBUG = false;
   public static boolean ENABLE_SPAWN_DISABLE = true;

   @SubscribeEvent
   static void onLoad(ModConfigEvent event) {
   }
}
