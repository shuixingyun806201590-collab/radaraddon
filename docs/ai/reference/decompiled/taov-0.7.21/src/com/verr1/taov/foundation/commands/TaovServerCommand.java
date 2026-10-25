package com.verr1.taov.foundation.commands;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.taov.Config;
import com.verr1.taov.TaovMod;
import com.verr1.taov.TaovServer;
import com.verr1.taov.blocks.ai_air.SharedAIData;
import com.verr1.taov.blocks.ai_air.TaovAirAwareness;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.experimental_ai.debug.AirDebugLevels;
import com.verr1.taov.experimental_ai.debug.AirDebugTraceService;
import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderService;
import com.verr1.taov.experimental_island.debug.IslandDebugChannel;
import com.verr1.taov.experimental_island.debug.IslandDebugLevels;
import com.verr1.taov.experimental_island.debug.IslandDebugService;
import com.verr1.taov.experimental_island.runtime.IslandLevelRuntime;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.context.IWorldContext;
import com.verr1.taov.foundation.ai.pathing.TestFinder;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.MinerBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.MinerResourceType;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.ship_summarizer.ShipSummarizer;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.misc.track.ConstraintClusterUtil;
import com.verr1.taov.mixinduck.IBlockStateDuck;
import com.verr1.taov.mixinduck.IServerChunkCacheDuck;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.worldmap.FactionRenderEntry;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMinecraftUtils;
import com.verr1.taov.util.TaovTeamUtils;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import net.shao.shaolib.ShaoLib;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;

@EventBusSubscriber(
   modid = "taov_core",
   bus = Bus.FORGE
)
public class TaovServerCommand {
   private static final double IMPROPER_RESISTANCE_THRESHOLD = 100.0;

   private static LiteralArgumentBuilder<CommandSourceStack> lt(String name) {
      return LiteralArgumentBuilder.literal(name);
   }

   private static <T> RequiredArgumentBuilder<CommandSourceStack, T> arg(String name, ArgumentType<T> type) {
      return RequiredArgumentBuilder.argument(name, type);
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)lt(
                                                                                                                                       "taov"
                                                                                                                                    )
                                                                                                                                    .then(
                                                                                                                                       lt(
                                                                                                                                             "disable-ai-collisions"
                                                                                                                                          )
                                                                                                                                          .executes(
                                                                                                                                             TaovServerCommand::disableAICollisions
                                                                                                                                          )
                                                                                                                                    ))
                                                                                                                                 .then(
                                                                                                                                    lt("track-debug")
                                                                                                                                       .then(
                                                                                                                                          arg(
                                                                                                                                                "on",
                                                                                                                                                BoolArgumentType.bool()
                                                                                                                                             )
                                                                                                                                             .executes(
                                                                                                                                                TaovServerCommand::trackDebugRenderInformation
                                                                                                                                             )
                                                                                                                                       )
                                                                                                                                 ))
                                                                                                                              .then(
                                                                                                                                 ((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)lt(
                                                                                                                                                               "island-debug"
                                                                                                                                                            )
                                                                                                                                                            .requires(
                                                                                                                                                               source -> source.m_6761_(
                                                                                                                                                                     2
                                                                                                                                                                  )
                                                                                                                                                            ))
                                                                                                                                                         .then(
                                                                                                                                                            lt(
                                                                                                                                                                  "status"
                                                                                                                                                               )
                                                                                                                                                               .executes(
                                                                                                                                                                  TaovServerCommand::islandDebugStatus
                                                                                                                                                               )
                                                                                                                                                         ))
                                                                                                                                                      .then(
                                                                                                                                                         lt(
                                                                                                                                                               "enable"
                                                                                                                                                            )
                                                                                                                                                            .then(
                                                                                                                                                               arg(
                                                                                                                                                                     "on",
                                                                                                                                                                     BoolArgumentType.bool()
                                                                                                                                                                  )
                                                                                                                                                                  .executes(
                                                                                                                                                                     TaovServerCommand::setIslandDebugEnabled
                                                                                                                                                                  )
                                                                                                                                                            )
                                                                                                                                                      ))
                                                                                                                                                   .then(
                                                                                                                                                      lt("log")
                                                                                                                                                         .then(
                                                                                                                                                            arg(
                                                                                                                                                                  "on",
                                                                                                                                                                  BoolArgumentType.bool()
                                                                                                                                                               )
                                                                                                                                                               .executes(
                                                                                                                                                                  TaovServerCommand::setIslandDebugLogging
                                                                                                                                                               )
                                                                                                                                                         )
                                                                                                                                                   ))
                                                                                                                                                .then(
                                                                                                                                                   lt("render")
                                                                                                                                                      .then(
                                                                                                                                                         arg(
                                                                                                                                                               "on",
                                                                                                                                                               BoolArgumentType.bool()
                                                                                                                                                            )
                                                                                                                                                            .executes(
                                                                                                                                                               TaovServerCommand::setIslandDebugRender
                                                                                                                                                            )
                                                                                                                                                      )
                                                                                                                                                ))
                                                                                                                                             .then(
                                                                                                                                                lt("observe")
                                                                                                                                                   .then(
                                                                                                                                                      arg(
                                                                                                                                                            "on",
                                                                                                                                                            BoolArgumentType.bool()
                                                                                                                                                         )
                                                                                                                                                         .executes(
                                                                                                                                                            TaovServerCommand::setIslandDebugObserve
                                                                                                                                                         )
                                                                                                                                                   )
                                                                                                                                             ))
                                                                                                                                          .then(
                                                                                                                                             lt("level")
                                                                                                                                                .then(
                                                                                                                                                   arg(
                                                                                                                                                         "level",
                                                                                                                                                         IntegerArgumentType.integer(
                                                                                                                                                            0,
                                                                                                                                                            3
                                                                                                                                                         )
                                                                                                                                                      )
                                                                                                                                                      .executes(
                                                                                                                                                         TaovServerCommand::setIslandDebugLevel
                                                                                                                                                      )
                                                                                                                                                )
                                                                                                                                          ))
                                                                                                                                       .then(
                                                                                                                                          lt("channel")
                                                                                                                                             .then(
                                                                                                                                                arg(
                                                                                                                                                      "name",
                                                                                                                                                      StringArgumentType.word()
                                                                                                                                                   )
                                                                                                                                                   .then(
                                                                                                                                                      arg(
                                                                                                                                                            "on",
                                                                                                                                                            BoolArgumentType.bool()
                                                                                                                                                         )
                                                                                                                                                         .executes(
                                                                                                                                                            TaovServerCommand::setIslandDebugChannel
                                                                                                                                                         )
                                                                                                                                                   )
                                                                                                                                             )
                                                                                                                                       ))
                                                                                                                                    .then(
                                                                                                                                       lt("clear")
                                                                                                                                          .executes(
                                                                                                                                             TaovServerCommand::clearIslandDebugSessions
                                                                                                                                          )
                                                                                                                                    )
                                                                                                                              ))
                                                                                                                           .then(
                                                                                                                              lt("ai-debug")
                                                                                                                                 .then(
                                                                                                                                    arg(
                                                                                                                                          "on",
                                                                                                                                          BoolArgumentType.bool()
                                                                                                                                       )
                                                                                                                                       .executes(
                                                                                                                                          TaovServerCommand::enableAIDebug
                                                                                                                                       )
                                                                                                                                 )
                                                                                                                           ))
                                                                                                                        .then(
                                                                                                                           ((LiteralArgumentBuilder)lt(
                                                                                                                                    "experimental-ai-debug"
                                                                                                                                 )
                                                                                                                                 .then(
                                                                                                                                    lt("status")
                                                                                                                                       .executes(
                                                                                                                                          TaovServerCommand::experimentalAIDebugStatus
                                                                                                                                       )
                                                                                                                                 ))
                                                                                                                              .then(
                                                                                                                                 ((LiteralArgumentBuilder)lt(
                                                                                                                                          "level"
                                                                                                                                       )
                                                                                                                                       .requires(
                                                                                                                                          source -> source.m_6761_(
                                                                                                                                                2
                                                                                                                                             )
                                                                                                                                       ))
                                                                                                                                    .then(
                                                                                                                                       arg(
                                                                                                                                             "level",
                                                                                                                                             StringArgumentType.word()
                                                                                                                                          )
                                                                                                                                          .executes(
                                                                                                                                             TaovServerCommand::setExperimentalAIDebugLevel
                                                                                                                                          )
                                                                                                                                    )
                                                                                                                              )
                                                                                                                        ))
                                                                                                                     .then(
                                                                                                                        ((LiteralArgumentBuilder)lt(
                                                                                                                                 "set-playerteam-level"
                                                                                                                              )
                                                                                                                              .requires(
                                                                                                                                 source -> source.m_6761_(2)
                                                                                                                              ))
                                                                                                                           .then(
                                                                                                                              arg(
                                                                                                                                    "level",
                                                                                                                                    IntegerArgumentType.integer(
                                                                                                                                       0, 5
                                                                                                                                    )
                                                                                                                                 )
                                                                                                                                 .executes(
                                                                                                                                    TaovServerCommand::setPlayerTeamLevel
                                                                                                                                 )
                                                                                                                           )
                                                                                                                     ))
                                                                                                                  .then(
                                                                                                                     ((LiteralArgumentBuilder)lt(
                                                                                                                              "set-playerteam-reputation"
                                                                                                                           )
                                                                                                                           .requires(
                                                                                                                              source -> source.m_6761_(2)
                                                                                                                           ))
                                                                                                                        .then(
                                                                                                                           arg(
                                                                                                                                 "reputation",
                                                                                                                                 DoubleArgumentType.doubleArg(
                                                                                                                                    0.0, 2.0
                                                                                                                                 )
                                                                                                                              )
                                                                                                                              .executes(
                                                                                                                                 TaovServerCommand::setPlayerTeamReputation
                                                                                                                              )
                                                                                                                        )
                                                                                                                  ))
                                                                                                               .then(
                                                                                                                  ((LiteralArgumentBuilder)lt("ai-avoid-proj")
                                                                                                                        .requires(source -> source.m_6761_(2)))
                                                                                                                     .then(
                                                                                                                        arg("on", BoolArgumentType.bool())
                                                                                                                           .executes(
                                                                                                                              TaovServerCommand::enableAIAvoidProj
                                                                                                                           )
                                                                                                                     )
                                                                                                               ))
                                                                                                            .then(
                                                                                                               ((LiteralArgumentBuilder)lt("mark-ai")
                                                                                                                     .requires(source -> source.m_6761_(2)))
                                                                                                                  .then(
                                                                                                                     arg("on", BoolArgumentType.bool())
                                                                                                                        .executes(TaovServerCommand::markAI)
                                                                                                                  )
                                                                                                            ))
                                                                                                         .then(
                                                                                                            lt("enable-chunk-track")
                                                                                                               .then(
                                                                                                                  arg("on", BoolArgumentType.bool())
                                                                                                                     .executes(
                                                                                                                        TaovServerCommand::enableChunkTrack
                                                                                                                     )
                                                                                                               )
                                                                                                         ))
                                                                                                      .then(
                                                                                                         lt("chunk-track")
                                                                                                            .executes(TaovServerCommand::trackChunkTick)
                                                                                                      ))
                                                                                                   .then(
                                                                                                      lt("ship-chunk-track")
                                                                                                         .executes(TaovServerCommand::trackShipChunks)
                                                                                                   ))
                                                                                                .then(
                                                                                                   lt("tick-chunk-track")
                                                                                                      .executes(TaovServerCommand::trackTickingChunks)
                                                                                                ))
                                                                                             .then(
                                                                                                lt("enable-better-exp")
                                                                                                   .then(
                                                                                                      arg("on", BoolArgumentType.bool())
                                                                                                         .executes(TaovServerCommand::enableBetterExp)
                                                                                                   )
                                                                                             ))
                                                                                          .then(
                                                                                             ((LiteralArgumentBuilder)lt("enable-spawn-cancel")
                                                                                                   .requires(source -> source.m_6761_(2)))
                                                                                                .then(
                                                                                                   arg("on", BoolArgumentType.bool())
                                                                                                      .executes(TaovServerCommand::enableSpawnDisable)
                                                                                                )
                                                                                          ))
                                                                                       .then(
                                                                                          ((LiteralArgumentBuilder)lt("enable-avoid-shooter")
                                                                                                .requires(source -> source.m_6761_(2)))
                                                                                             .then(
                                                                                                arg("on", BoolArgumentType.bool())
                                                                                                   .executes(TaovServerCommand::enableAvoidShooter)
                                                                                             )
                                                                                       ))
                                                                                    .then(
                                                                                       ((LiteralArgumentBuilder)lt("set-challenge-period")
                                                                                             .requires(source -> source.m_6761_(2)))
                                                                                          .then(
                                                                                             arg("challenge", BoolArgumentType.bool())
                                                                                                .executes(TaovServerCommand::setChallengePeriod)
                                                                                          )
                                                                                    ))
                                                                                 .then(
                                                                                    ((LiteralArgumentBuilder)lt("load-vschem")
                                                                                          .requires(source -> source.m_6761_(2)))
                                                                                       .then(
                                                                                          arg("name", StringArgumentType.string())
                                                                                             .executes(TaovServerCommand::loadVschem)
                                                                                       )
                                                                                 ))
                                                                              .then(
                                                                                 ((LiteralArgumentBuilder)lt("disable-cluster-collision")
                                                                                       .requires(source -> source.m_6761_(2)))
                                                                                    .executes(TaovServerCommand::disableClusterCollision)
                                                                              ))
                                                                           .then(
                                                                              ((LiteralArgumentBuilder)lt("set-island-in-war")
                                                                                    .requires(source -> source.m_6761_(2)))
                                                                                 .then(
                                                                                    arg("war", BoolArgumentType.bool())
                                                                                       .executes(TaovServerCommand::setIslandInWar)
                                                                                 )
                                                                           ))
                                                                        .then(lt("force-reconcile").executes(TaovServerCommand::forceReconcile)))
                                                                     .then(
                                                                        ((LiteralArgumentBuilder)lt("roll-island-attributes")
                                                                              .requires(source -> source.m_6761_(2)))
                                                                           .executes(TaovServerCommand::rollAttributes)
                                                                     ))
                                                                  .then(
                                                                     ((LiteralArgumentBuilder)lt("set-island-friendliness")
                                                                           .requires(source -> source.m_6761_(2)))
                                                                        .then(
                                                                           arg("friendliness", DoubleArgumentType.doubleArg(0.0, 1.0))
                                                                              .executes(TaovServerCommand::setIslandFriendliness)
                                                                        )
                                                                  ))
                                                               .then(
                                                                  ((LiteralArgumentBuilder)lt("add-research-points").requires(source -> source.m_6761_(2)))
                                                                     .then(
                                                                        arg("points", IntegerArgumentType.integer(0))
                                                                           .executes(TaovServerCommand::addResearchPoint)
                                                                     )
                                                               ))
                                                            .then(
                                                               ((LiteralArgumentBuilder)lt("reset-tech-tree").requires(source -> source.m_6761_(2)))
                                                                  .then(arg("tree", StringArgumentType.string()).executes(TaovServerCommand::resetTechTree))
                                                            ))
                                                         .then(
                                                            ((LiteralArgumentBuilder)lt("set-safespot-level").requires(source -> source.m_6761_(2)))
                                                               .then(
                                                                  arg("level", IntegerArgumentType.integer(1, 5)).executes(TaovServerCommand::setSafeSpotLevel)
                                                               )
                                                         ))
                                                      .then(
                                                         ((LiteralArgumentBuilder)lt("add-ally-to-shipdock").requires(source -> source.m_6761_(2)))
                                                            .then(
                                                               Commands.m_82129_("namespace", StringArgumentType.word())
                                                                  .then(
                                                                     Commands.m_82129_("name", StringArgumentType.word())
                                                                        .executes(TaovServerCommand::addAllyToShipdock)
                                                                  )
                                                            )
                                                      ))
                                                   .then(
                                                      ((LiteralArgumentBuilder)lt("clear-ally-shipdock").requires(source -> source.m_6761_(2)))
                                                         .executes(TaovServerCommand::clearAllyShipdock)
                                                   ))
                                                .then(
                                                   ((LiteralArgumentBuilder)lt("add-constructable-ally").requires(source -> source.m_6761_(2)))
                                                      .then(
                                                         Commands.m_82129_("namespace", StringArgumentType.word())
                                                            .then(
                                                               Commands.m_82129_("name", StringArgumentType.word())
                                                                  .then(
                                                                     Commands.m_82129_("cost", IntegerArgumentType.integer(1, 300))
                                                                        .executes(TaovServerCommand::addConstructableAlly)
                                                                  )
                                                            )
                                                      )
                                                ))
                                             .then(
                                                ((LiteralArgumentBuilder)lt("force-set-ally").requires(source -> source.m_6761_(2)))
                                                   .then(
                                                      Commands.m_82129_("ally", BoolArgumentType.bool())
                                                         .then(
                                                            Commands.m_82129_("metropolitan", BoolArgumentType.bool())
                                                               .executes(TaovServerCommand::forceSetAlly)
                                                         )
                                                   )
                                             ))
                                          .then(
                                             ((LiteralArgumentBuilder)lt("summarize-ship").requires(source -> source.m_6761_(2)))
                                                .executes(TaovServerCommand::summarizeShip)
                                          ))
                                       .then(
                                          ((LiteralArgumentBuilder)lt("set-team-max-deploy").requires(source -> source.m_6761_(2)))
                                             .then(arg("maxDeploy", IntegerArgumentType.integer(1, 100)).executes(TaovServerCommand::setTeamMaxDeploy))
                                       ))
                                    .then(
                                       ((LiteralArgumentBuilder)lt("initialize-ai-ship").requires(source -> source.m_6761_(2)))
                                          .then(arg("count", IntegerArgumentType.integer(1, 30)).executes(TaovServerCommand::loadShipChunk))
                                    ))
                                 .then(
                                    ((LiteralArgumentBuilder)lt("reset-spawn").requires(source -> source.m_6761_(2))).executes(TaovServerCommand::resetSpawn)
                                 ))
                              .then(
                                 ((LiteralArgumentBuilder)lt("merge-island").requires(source -> source.m_6761_(2)))
                                    .then(arg("merge", BoolArgumentType.bool()).executes(TaovServerCommand::mergeIsland))
                              ))
                           .then(((LiteralArgumentBuilder)lt("add-ad").requires(source -> source.m_6761_(2))).executes(TaovServerCommand::addAd)))
                        .then(((LiteralArgumentBuilder)lt("clear-news").requires(source -> source.m_6761_(2))).executes(TaovServerCommand::clearNews)))
                     .then(
                        ((LiteralArgumentBuilder)lt("add-custom-ad").requires(source -> source.m_6761_(2)))
                           .then(arg("ad", StringArgumentType.string()).executes(TaovServerCommand::addCustomAd))
                     ))
                  .then(
                     ((LiteralArgumentBuilder)lt("correct-all-islands").requires(source -> source.m_6761_(2))).executes(TaovServerCommand::correctAllIslands)
                  ))
               .then(((LiteralArgumentBuilder)lt("roll-island-mines").requires(source -> source.m_6761_(2))).executes(TaovServerCommand::rollMines)))
            .then(
               ((LiteralArgumentBuilder)lt("export-improper-resistance").requires(source -> source.m_6761_(2)))
                  .then(
                     arg("either", BoolArgumentType.bool()).then(arg("details", BoolArgumentType.bool()).executes(TaovServerCommand::exportImproperResistance))
                  )
            )
      );
   }

   public static int loadVschem(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         String name = (String)context.getArgument("name", String.class);
         ItemStack is = new ItemStack(TaovItems.SCHEMATIC_ITEM);
         is.m_41784_().m_128359_("vschem", name);
         player.m_36176_(is, true);
         return 1;
      }
   }

   public static int disableClusterCollision(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         List<ServerShip> allShips = AIServer.MANAGER.getAllShips();
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         ServerShipWorldCore ssw = VSGameUtilsKt.getShipObjectWorld(level);

         for (ServerShip s : allShips) {
            for (Long b : ConstraintClusterUtil.clusterOf(s.getId())) {
               ssw.disableCollisionBetweenBodies(s.getId(), b);
            }
         }

         return 1;
      }
   }

   public static int enableSpawnDisable(CommandContext<CommandSourceStack> context) {
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      Config.ENABLE_SPAWN_DISABLE = on;
      return 1;
   }

   public static int trackAILock(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         Map<Long, Integer> lockMap0 = SharedAIData.AIR.lockMap();
         Map<Long, Integer> lockMap1 = SharedAIData.NAVAL.lockMap();
         player.m_213846_(Component.m_237113_("AI Air Lock Map: " + lockMap0));
         player.m_213846_(Component.m_237113_("AI Naval Lock Map: " + lockMap1));
         return 1;
      }
   }

   public static int trackChunkTick(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         if (level.m_7726_() instanceof IServerChunkCacheDuck duck) {
            long counts = duck.taovMod$latestChunkCount();
            long iterated_ship = duck.taovMod$iteratedShipChunkCount();
            player.m_213846_(Component.m_237113_("Latest chunk tick counts: " + counts + " iterated ship: " + iterated_ship));
         }

         return 1;
      }
   }

   public static int trackTickingChunks(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         if (level.m_7726_() instanceof IServerChunkCacheDuck duck) {
            long count = duck.taovMod$tickChunkCount();
            long scount = duck.taovMod$tickShipChunkCount();
            player.m_213846_(Component.m_237113_("Tick chunk counts: " + count + " ship: " + scount));
         }

         return 1;
      }
   }

   public static int trackShipChunks(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         if (level.m_7726_() instanceof IServerChunkCacheDuck duck) {
            long count = duck.taovMod$countShipYardChunk();
            player.m_213846_(Component.m_237113_("Shipyard chunk counts: " + count));
         }

         return 1;
      }
   }

   public static int enableBetterExp(CommandContext<CommandSourceStack> context) {
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      Config.ENABLE_SHIP_BLOCKING_EXPLOSION = on;
      return 1;
   }

   public static int enableAvoidShooter(CommandContext<CommandSourceStack> context) {
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      Config.ENABLE_AVOID_SHOOTER = on;
      return 1;
   }

   public static int markAI(CommandContext<CommandSourceStack> context) {
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         if (player.m_19907_(10.0, 1.0F, false) instanceof BlockHitResult blockHitResult) {
            WorldBlockPos pos = WorldBlockPos.of(player.m_9236_(), blockHitResult.m_82425_());
            ServerShip ship = AIServer.MANAGER.getShipAt(pos).orElse(null);
            if (ship == null) {
               source.m_81352_(Component.m_237113_("No ship found at your vicinity!"));
               return 0;
            } else {
               if (on) {
                  AIServer.MANAGER.markAsAI(ship.getId());
               } else {
                  AIServer.MANAGER.unMarkAI(ship.getId());
               }

               return 1;
            }
         } else {
            return 0;
         }
      }
   }

   public static int checkResistance(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         if (player.m_19907_(10.0, 1.0F, false) instanceof BlockHitResult blockHitResult) {
            BlockPos pos = blockHitResult.m_82425_();
            ServerLevel level = player.m_284548_();
            if (level.m_8055_(pos) instanceof IBlockStateDuck duck) {
               double ratio = duck.taovmod$modifiedExplosionResistance();
               player.m_213846_(Component.m_237113_("nerf ratio: " + ratio));
            }

            return 1;
         } else {
            return 0;
         }
      }
   }

   public static int enableChunkTrack(CommandContext<CommandSourceStack> context) {
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      Config.ENABLE_CHUNK_TRACK_DEBUG = on;
      return 1;
   }

   public static int enableAIAvoidProj(CommandContext<CommandSourceStack> context) {
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      TaovAirAwareness.AVOID_PROJECTILES = on;
      return 1;
   }

   public static int enableAIDebug(CommandContext<CommandSourceStack> context) {
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      TaovDebugUtils.LOGGER.turn(on);
      return 1;
   }

   public static int experimentalAIDebugStatus(CommandContext<CommandSourceStack> context) {
      int renderLevel = AIDebugRenderService.globalLevel();
      int traceLevel = AirDebugTraceService.globalLevel();
      return sendCommandFeedback(
         (CommandSourceStack)context.getSource(),
         "Experimental AI debug render="
            + AirDebugLevels.nameOf(renderLevel)
            + "("
            + renderLevel
            + ") trace="
            + AirDebugLevels.nameOf(traceLevel)
            + "("
            + traceLevel
            + ")"
      );
   }

   public static int setExperimentalAIDebugLevel(CommandContext<CommandSourceStack> context) {
      String rawLevel = StringArgumentType.getString(context, "level");
      int level = AirDebugLevels.parse(rawLevel);
      if (level == Integer.MIN_VALUE) {
         ((CommandSourceStack)context.getSource()).m_81352_(Component.m_237113_("Unknown experimental AI debug level. Options: " + AirDebugLevels.joinedIds()));
         return 0;
      } else {
         AIDebugRenderService.setGlobalLevel(level);
         AirDebugTraceService.setGlobalLevel(level);
         return sendCommandFeedback((CommandSourceStack)context.getSource(), "Experimental AI debug level=" + AirDebugLevels.nameOf(level) + "(" + level + ")");
      }
   }

   public static int trackDebugRenderInformation(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         if (on) {
            TaovServer.RENDER_DISPATCHER.track(player);
         } else {
            TaovServer.RENDER_DISPATCHER.detrack(player);
         }

         return 1;
      }
   }

   public static int detrackDebugRenderInformation(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         TaovServer.RENDER_DISPATCHER.detrack(player);
         return 1;
      }
   }

   public static int islandDebugStatus(CommandContext<CommandSourceStack> context) {
      return sendCommandFeedback((CommandSourceStack)context.getSource(), "Island debug: " + IslandDebugService.describeSettings());
   }

   public static int setIslandDebugEnabled(CommandContext<CommandSourceStack> context) {
      boolean on = BoolArgumentType.getBool(context, "on");
      IslandDebugService.setEnabled(on);
      return sendCommandFeedback((CommandSourceStack)context.getSource(), "Island debug enabled=" + on);
   }

   public static int setIslandDebugLogging(CommandContext<CommandSourceStack> context) {
      boolean on = BoolArgumentType.getBool(context, "on");
      IslandDebugService.setLogEnabled(on);
      return sendCommandFeedback((CommandSourceStack)context.getSource(), "Island debug log=" + on);
   }

   public static int setIslandDebugRender(CommandContext<CommandSourceStack> context) {
      boolean on = BoolArgumentType.getBool(context, "on");
      IslandDebugService.setRenderEnabled(on);
      return sendCommandFeedback((CommandSourceStack)context.getSource(), "Island debug render=" + on);
   }

   public static int setIslandDebugObserve(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         boolean on = BoolArgumentType.getBool(context, "on");
         ServerPlayer player = source.m_230896_();
         if (on) {
            TaovServer.RENDER_DISPATCHER.track(player);
         } else {
            TaovServer.RENDER_DISPATCHER.detrack(player);
         }

         return sendCommandFeedback(source, "Island debug observer=" + on);
      }
   }

   public static int setIslandDebugLevel(CommandContext<CommandSourceStack> context) {
      int level = IntegerArgumentType.getInteger(context, "level");
      IslandDebugService.setLevel(level);
      return sendCommandFeedback(
         (CommandSourceStack)context.getSource(),
         "Island debug level=" + IslandDebugLevels.nameOf(IslandDebugService.level()) + "(" + IslandDebugService.level() + ")"
      );
   }

   public static int setIslandDebugChannel(CommandContext<CommandSourceStack> context) {
      String rawName = StringArgumentType.getString(context, "name");
      boolean on = BoolArgumentType.getBool(context, "on");
      if (!"all".equalsIgnoreCase(rawName)) {
         IslandDebugChannel channel = IslandDebugChannel.parse(rawName);
         if (channel == null) {
            ((CommandSourceStack)context.getSource())
               .m_81352_(Component.m_237113_("Unknown island debug channel. Options: all, " + IslandDebugChannel.joinedIds()));
            return 0;
         } else {
            IslandDebugService.setChannelEnabled(channel, on);
            return sendCommandFeedback((CommandSourceStack)context.getSource(), "Island debug channel " + channel.id() + "=" + on);
         }
      } else {
         for (IslandDebugChannel channel : IslandDebugChannel.values()) {
            IslandDebugService.setChannelEnabled(channel, on);
         }

         return sendCommandFeedback((CommandSourceStack)context.getSource(), "Island debug all channels=" + on);
      }
   }

   public static int clearIslandDebugSessions(CommandContext<CommandSourceStack> context) {
      IslandLevelRuntime.clearAllDebugSessions();
      return sendCommandFeedback((CommandSourceStack)context.getSource(), "Cleared island debug event sessions");
   }

   public static int disableAICollisions(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         List<ServerShip> ships = AIServer.MANAGER.getAllShips();
         ServerShipWorldCore ssw = VSGameUtilsKt.getShipObjectWorld(level);
         AIServer.MANAGER.listAllAI().forEach(ais -> ships.forEach(s -> ssw.disableCollisionBetweenBodies(ais, s.getId())));
         return 1;
      }
   }

   public static int getClearance(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         Player player = source.m_230896_();
         int x = player.m_20183_().m_123341_();
         int z = player.m_20183_().m_123343_();
         IWorld world = IWorld.ofActual(player.m_9236_());
         player.m_213846_(Component.m_237113_("Clearance: " + TaovServer.CLEARANCE_WORKER.getAsync(x, z, world)));
         return 1;
      }
   }

   public static int pathFindInit(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         TestFinder.init(source.m_230896_().m_284548_());
         return 1;
      }
   }

   public static int pathFindSetStart(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         TestFinder.setStart(BlockPos.m_274446_(source.m_230896_().m_146892_()));
         return 1;
      }
   }

   public static int pathFindSetEnd(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         TestFinder.setEnd(BlockPos.m_274446_(source.m_230896_().m_146892_()));
         return 1;
      }
   }

   public static int pathFindStart(CommandContext<CommandSourceStack> context) {
      TestFinder.start();
      return 1;
   }

   public static int seeDepth(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         int x = player.m_20183_().m_123341_();
         int z = player.m_20183_().m_123343_();
         player.m_213846_(Component.m_237113_(IWorldContext.depthAt(x, z, IWorld.ofLoaded(level)) + ""));
         player.m_213846_(Component.m_237113_(IWorldContext.depthAt(x, z, IWorld.ofCached(level, ShaoLib.WORKER)) + ""));
         player.m_213846_(Component.m_237113_(TaovAISpawningUtils.navalAvailable(player.m_20183_(), level) + ""));
         return 1;
      }
   }

   public static int seeGround(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         Vec3 view = player.m_20252_(1.0F);
         Vec3 start = player.m_146892_();
         BlockHitResult res = TaovMinecraftUtils.traverseDepth(level, start, view, 64.0, 1.0, 2.0, false);
         double dist = res.m_82425_().m_252807_().m_82554_(start);
         player.m_213846_(Component.m_237113_(dist + ""));
         return 1;
      }
   }

   public static int setPlayerTeamLevel(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         int teamLevel = (Integer)context.getArgument("level", Integer.class);
         TaovTeamUtils.setPlayerTeamLevel(player, level, teamLevel);
         return 1;
      }
   }

   public static int setPlayerTeamReputation(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         double reputation = (Double)context.getArgument("reputation", Double.class);
         TaovTeamUtils.setPlayerTeamReputation(player, level, reputation);
         return 1;
      }
   }

   public static int setIslandInWar(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         Optional<TaovFactionData> factionOption = TaovIslandUtils.getFactionAt(level, player.m_20183_());
         if (factionOption.isEmpty()) {
            return 0;
         } else {
            boolean war = (Boolean)context.getArgument("war", Boolean.class);
            TaovFactionData faction = factionOption.get();
            IslandPlayerRelationData relationData = TaovIslandUtils.getFactionPlayerRelation(faction, playerKey);
            if (war) {
               relationData.status = IslandStatus.CONFLICT;
               relationData.timeLeft = 40;
            } else {
               relationData.status = IslandStatus.NORMAL;
               relationData.timeLeft = -1;
            }

            TaovIslandStatsStorage.get(level).m_77762_();
            return 1;
         }
      }
   }

   public static int forceReconcile(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         Optional<TaovIslandStatsData> islandOption = TaovIslandUtils.getClosestIsland(level, player.m_20183_());
         if (islandOption.isEmpty()) {
            return 0;
         } else {
            TaovIslandStatsData island = islandOption.get();
            TaovIslandStatsStorage.get(level).m_77762_();
            return 1;
         }
      }
   }

   public static int rollAttributes(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         Optional<TaovIslandStatsData> islandOption = TaovIslandUtils.getClosestIsland(level, player.m_20183_());
         if (islandOption.isEmpty()) {
            return 0;
         } else {
            TaovIslandStatsData island = islandOption.get();
            island.attributes.attractiveness = 0.3 + Math.random() * 0.5;
            island.attributes.foodResource = 0.3 + Math.random() * 0.5;
            island.attributes.oreResource = 0.3 + Math.random() * 0.5;
            TaovIslandStatsStorage.get(level).m_77762_();
            return 1;
         }
      }
   }

   public static int rollMines(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         Optional<TaovIslandStatsData> islandOption = TaovIslandUtils.getClosestIsland(level, player.m_20183_());
         if (islandOption.isEmpty()) {
            return 0;
         } else {
            TaovIslandStatsData island = islandOption.get();
            List<BuildingData> buildings = TaovIslandUtils.collectBuildings(island);

            for (MinerBuildingData mine : TaovIslandUtils.getBuildingsByType(buildings, BuildingType.MINER)) {
               mine.resourceType = MinerResourceType.randomType();
            }

            TaovIslandStatsStorage.get(level).m_77762_();
            return 1;
         }
      }
   }

   public static int setIslandFriendliness(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         Optional<TaovIslandStatsData> islandOption = TaovIslandUtils.getClosestIsland(level, player.m_20183_());
         if (islandOption.isEmpty()) {
            return 0;
         } else {
            TaovIslandStatsData island = islandOption.get();
            TaovIslandStatsStorage.get(level).m_77762_();
            return 1;
         }
      }
   }

   public static int seeDepthAt(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         int x = IntegerArgumentType.getInteger(context, "x");
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         player.m_213846_(Component.m_237113_(IWorldContext.depthAt(x, x, IWorld.ofLoaded(level)) + ""));
         player.m_213846_(Component.m_237113_(IWorldContext.depthAt(x, x, IWorld.ofCached(level, ShaoLib.WORKER)) + ""));
         player.m_213846_(Component.m_237113_(TaovAISpawningUtils.navalAvailable(new BlockPos(x, player.m_20183_().m_123342_(), x), level) + ""));
         player.m_213846_(Component.m_237113_(TaovAISpawningUtils.isPointSolid(new BlockPos(x, player.m_20183_().m_123342_(), x), 3, 4, level) + ""));
         return 1;
      }
   }

   public static int setChallengePeriod(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         boolean challenge = BoolArgumentType.getBool(context, "challenge");
         ServerPlayer player = source.m_230896_();
         TaovPlayerStatsStorage storage = TaovPlayerStatsStorage.get((ServerLevel)player.m_9236_());
         TaovPlayerStatsData playerData = storage.getOrCreate(TaovTeamUtils.getPlayerDataKey(player));
         playerData.challengePeriod = challenge;
         return 1;
      }
   }

   public static int addResearchPoint(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         int points = IntegerArgumentType.getInteger(context, "points");
         ServerPlayer player = source.m_230896_();
         TaovTeamTechStorage storage = TaovTeamTechStorage.get((ServerLevel)player.m_9236_());
         TaovTeamTechTreeData data = storage.getOrCreate(TaovTeamUtils.getPlayerDataKey(player));
         data.research_points += points;
         storage.m_77762_();
         return 1;
      }
   }

   public static int resetTechTree(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         String tree = StringArgumentType.getString(context, "tree");
         ServerPlayer player = source.m_230896_();
         TaovTeamTechStorage storage = TaovTeamTechStorage.get((ServerLevel)player.m_9236_());
         TaovTeamTechTreeData data = storage.getOrCreate(TaovTeamUtils.getPlayerDataKey(player));
         if (data.techTrees.containsKey(tree)) {
            data.techTrees.remove(tree);
            storage.m_77762_();
         }

         return 1;
      }
   }

   public static int setSafeSpotLevel(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         int safeSpotLevel = IntegerArgumentType.getInteger(context, "level");
         ServerPlayer player = source.m_230896_();
         Optional<TaovSafeSpotData> safeSpot = TaovIslandUtils.getSafespotAt(player.m_20097_(), player.m_284548_());
         if (safeSpot.isPresent()) {
            safeSpot.get().harborLevel = safeSpotLevel;
            safeSpot.get().upgradeProgress = 0.0;
            TaovSafeSpotStorage.get(player.m_284548_()).m_77762_();
         }

         return 1;
      }
   }

   public static int addAllyToShipdock(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         String namespace = StringArgumentType.getString(context, "namespace");
         String name = StringArgumentType.getString(context, "name");
         ServerPlayer player = source.m_230896_();
         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovTeamShipdockData shipdock = TaovTeamShipdockStorage.get(player.m_284548_()).getOrCreate(playerKey);
         AIVehicleUnit vehicle = new AIVehicleUnit(namespace, name, "taov_core:ship", 100, "taov_core:normal", 1, 150);
         shipdock.reserved.add(vehicle);
         TaovTeamShipdockStorage.get(player.m_284548_()).m_77762_();
         return 1;
      }
   }

   public static int clearAllyShipdock(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovTeamShipdockData shipdock = TaovTeamShipdockStorage.get(player.m_284548_()).getOrCreate(playerKey);
         shipdock.reserved.clear();
         TaovTeamShipdockStorage.get(player.m_284548_()).m_77762_();
         return 1;
      }
   }

   public static int addConstructableAlly(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         String namespace = StringArgumentType.getString(context, "namespace");
         String name = StringArgumentType.getString(context, "name");
         int cost = IntegerArgumentType.getInteger(context, "cost");
         ServerPlayer player = source.m_230896_();
         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovTeamShipdockData shipdock = TaovTeamShipdockStorage.get(player.m_284548_()).getOrCreate(playerKey);
         AIVehicleUnit vehicle = new AIVehicleUnit(namespace, name, "taov_core:ship", cost, "taov_core:normal", 1, 150);
         shipdock.researched.put(vehicle.namespace + ":" + vehicle.name, vehicle);
         TaovTeamShipdockStorage.get(player.m_284548_()).m_77762_();
         return 1;
      }
   }

   public static int forceSetAlly(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(player.m_284548_());
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(playerKey);
         TaovFactionStorage factionStorage = TaovFactionStorage.get(player.m_284548_());
         boolean setAlly = BoolArgumentType.getBool(context, "ally");
         boolean metropolitan = BoolArgumentType.getBool(context, "metropolitan");
         if (setAlly) {
            Optional<TaovFactionData> newAllyOpt = TaovIslandUtils.getFactionAt(player.m_284548_(), player.m_20097_());
            if (newAllyOpt.isEmpty()) {
               return 0;
            }

            TaovFactionData newAlly = newAllyOpt.get();
            if (playerData.allied) {
               TaovFactionData faction = factionStorage.get(playerData.allyFactionId);
               if (faction != null) {
                  IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, playerKey);
                  relation.isAlly = false;
                  relation.isMetropolitan = false;
                  faction.hasMetropolitan = false;
               }
            }

            playerData.allied = true;
            playerData.isMetropolitan = metropolitan;
            playerData.allyFactionId = newAlly.factionId;
            newAlly.hasMetropolitan = metropolitan;
            IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(newAlly, playerKey);
            relation.isAlly = true;
            relation.isMetropolitan = metropolitan;
            relation.friendliness = 0.6;
            relation.timeLeft = -1;
            relation.status = IslandStatus.NORMAL;
         } else {
            if (!playerData.allied) {
               return 0;
            }

            TaovFactionData faction = factionStorage.get(playerData.allyFactionId);
            if (faction != null) {
               IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, playerKey);
               relation.isAlly = false;
               relation.isMetropolitan = false;
               faction.hasMetropolitan = false;
            }

            playerData.allied = false;
            playerData.isMetropolitan = false;
         }

         factionStorage.m_77762_();
         playerStorage.m_77762_();
         return 1;
      }
   }

   public static int summarizeShip(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         HitResult hit = player.m_19907_(100.0, 1.0F, false);
         if (hit instanceof BlockHitResult blockHitResult && hit.m_6662_() != Type.MISS) {
            ServerShip ship = AIServer.MANAGER.getShipAt(WorldBlockPos.of(player.m_9236_(), blockHitResult.m_82425_())).orElse(null);
            if (ship == null) {
               source.m_81352_(Component.m_237113_("You are not looking at a ship"));
               return 0;
            }

            if (!AIServer.MANAGER.isAI(ship.getId())) {
               source.m_81352_(Component.m_237113_("The ship you are looking at is not an AI ship"));
               return 0;
            }

            try {
               Path out = ShipSummarizer.summarize(player.m_284548_(), ship);
               source.m_288197_(() -> Component.m_237113_("Exported ship summary to " + out), false);
               return 1;
            } catch (Exception var7) {
               TaovMod.LOGGER.error("Failed to summarize ship {}", ship.getId(), var7);
               source.m_81352_(Component.m_237113_("Failed to export ship summary: " + var7.getMessage()));
               return 0;
            }
         }

         source.m_81352_(Component.m_237113_("You are not looking at any block"));
         return 0;
      }
   }

   public static int setTeamMaxDeploy(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         int maxDeploy = IntegerArgumentType.getInteger(context, "maxDeploy");
         ServerPlayer player = source.m_230896_();
         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(player.m_284548_());
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(playerKey);
         playerData.maxDeployedAlly = maxDeploy;
         playerStorage.m_77762_();
         return 1;
      }
   }

   public static int loadShipChunk(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         int count = IntegerArgumentType.getInteger(context, "count");
         TaovAISpawningUtils.spawnToLoadChunk(source.m_230896_().m_284548_(), count);
         return 1;
      }
   }

   public static int resetSpawn(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         source.m_230896_().m_9158_(Level.f_46428_, null, 0.0F, false, true);
         return 1;
      }
   }

   public static int mergeIsland(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         boolean merge = BoolArgumentType.getBool(context, "merge");
         String playerKey = TaovTeamUtils.getPlayerDataKey(source.m_230896_());
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(source.m_81372_());
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(playerKey);
         ServerPlayer player = source.m_230896_();
         ServerLevel level = player.m_284548_();
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         Optional<TaovIslandStatsData> islandOpt = TaovIslandUtils.getIslandAt(level, player.m_20183_());
         if (islandOpt.isEmpty()) {
            source.m_81352_(Component.m_237113_("You are not standing in any island"));
            return 0;
         } else {
            TaovIslandStatsData island = islandOpt.get();
            long islandKey = island.pos.m_121878_();
            if (merge) {
               if (playerData.isMetropolitan) {
                  TaovFactionData ownFaction = factionStorage.get(playerData.allyFactionId);
                  if (ownFaction == null) {
                     source.m_81352_(Component.m_237113_("Your metropolitan faction no longer exists"));
                     return 0;
                  } else if (island.faction == ownFaction.factionId) {
                     source.m_81352_(Component.m_237113_("This island already belongs to your faction"));
                     return 0;
                  } else {
                     TaovIslandUtils.moveIslandToFaction(level, islandKey, ownFaction.factionId);
                     playerStorage.m_77762_();
                     factionStorage.m_77762_();
                     return sendCommandFeedback(source, "Island merged into your faction " + ownFaction.factionId);
                  }
               } else {
                  TaovIslandUtils.getPlayerAlly(playerKey, level).ifPresent(oldAlly -> {
                     IslandPlayerRelationData oldRelation = TaovIslandUtils.getFactionPlayerRelation(oldAlly, playerKey);
                     oldRelation.isAlly = false;
                     oldRelation.isMetropolitan = false;
                  });
                  TaovFactionData newFaction = TaovIslandUtils.independIsland(level, islandKey, true);
                  if (newFaction == null) {
                     source.m_81352_(Component.m_237113_("Failed to make this island independent"));
                     return 0;
                  } else {
                     setPlayerMetropolitan(newFaction, playerKey, playerData, true);
                     playerStorage.m_77762_();
                     factionStorage.m_77762_();
                     TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(newFaction));
                     return sendCommandFeedback(source, "New faction " + newFaction.factionId + " created, you are its metropolitan");
                  }
               }
            } else {
               long originalFactionId = island.faction;
               TaovFactionData originalFaction = factionStorage.get(originalFactionId);
               boolean ruledByPlayer = playerData.isMetropolitan && playerData.allyFactionId == originalFactionId;
               boolean lastIsland = ruledByPlayer && originalFaction != null && originalFaction.islands.size() <= 1;
               TaovFactionData newHost = TaovIslandUtils.transferOrIndependentIsland(level, islandKey, originalFactionId);
               if (newHost == null) {
                  source.m_81352_(Component.m_237113_("Failed to remove the island from its faction"));
                  return 0;
               } else {
                  if (lastIsland) {
                     setPlayerMetropolitan(originalFaction, playerKey, playerData, false);
                     TaovFactionData survivor = factionStorage.get(originalFactionId);
                     if (survivor != null) {
                        TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(survivor));
                     }
                  }

                  playerStorage.m_77762_();
                  factionStorage.m_77762_();
                  return sendCommandFeedback(
                     source, lastIsland ? "Island removed, you are no longer a metropolitan" : "Island removed, it now belongs to faction " + newHost.factionId
                  );
               }
            }
         }
      }
   }

   public static int addAd(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      ServerLevel level = source.m_81372_();
      TaovWorldStatsStorage.get(level).addNews(NewsEntry.randomAd(), 1.0, -1.0);
      return 1;
   }

   public static int clearNews(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      ServerLevel level = source.m_81372_();
      TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
      worldStorage.getOrCreate(0L).news.clear();
      worldStorage.m_77762_();
      return 1;
   }

   public static int addCustomAd(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      ServerLevel level = source.m_81372_();
      String ad = StringArgumentType.getString(context, "ad");
      TaovWorldStatsStorage.get(level).addNews(NewsEntry.customAd(ad), 1.0, -1.0);
      return 1;
   }

   public static int correctAllIslands(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      ServerLevel level = source.m_81377_().m_129783_();
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
      int fixedFactionKeys = 0;
      int danglingIslandRefs = 0;
      int fixedMembership = 0;
      int removedFactions = 0;
      int createdFactions = 0;
      int migratedCapitals = 0;
      int fixedCapitalFlags = 0;
      int demotedMetropolitans = 0;
      int fixedTeams = 0;
      int misplacedIslands = 0;
      long[] islandKeys = islandStorage.getMap().keySet().toLongArray();
      long[] factionKeys = factionStorage.getMap().keySet().toLongArray();
      Set<Long> existingIslands = new LinkedHashSet<>();

      for (long islandKey : islandKeys) {
         existingIslands.add(islandKey);
         TaovIslandStatsData island = islandStorage.get(islandKey);
         if (island != null && island.pos.m_121878_() != islandKey) {
            misplacedIslands++;
         }
      }

      for (long factionKey : factionKeys) {
         TaovFactionData faction = factionStorage.get(factionKey);
         if (faction != null) {
            if (faction.factionId != factionKey) {
               faction.factionId = factionKey;
               fixedFactionKeys++;
            }

            for (Long islandKeyx : faction.islands) {
               if (islandKeyx == null || !existingIslands.contains(islandKeyx)) {
                  danglingIslandRefs++;
               }
            }
         }
      }

      fixedMembership += rebuildFactionMembership(factionStorage, collectFactionMembers(islandStorage, islandKeys));

      for (long factionKeyx : factionKeys) {
         TaovFactionData faction = factionStorage.get(factionKeyx);
         if (faction != null && faction.islands.isEmpty()) {
            TaovIslandUtils.releaseFactionAllies(level, faction);
            factionStorage.remove(factionKeyx);
            TaovNetworks.syncFactionRemove(factionKeyx);
            removedFactions++;
         }
      }

      for (long islandKeyxx : islandKeys) {
         TaovIslandStatsData island = islandStorage.get(islandKeyxx);
         if (island != null && !factionStorage.contains(island.faction)) {
            TaovFactionData host = factionStorage.get(islandKeyxx);
            if (host == null) {
               host = TaovIslandUtils.createNewFaction(level, BlockPos.m_122022_(islandKeyxx));
               createdFactions++;
            }

            island.faction = host.factionId;
            island.isCapital = true;
         }
      }

      fixedMembership += rebuildFactionMembership(factionStorage, collectFactionMembers(islandStorage, islandKeys));

      for (long factionKeyxx : factionStorage.getMap().keySet().toLongArray()) {
         TaovFactionData faction = factionStorage.get(factionKeyxx);
         if (faction != null && !faction.islands.isEmpty()) {
            long capital = factionKeyxx;
            if (!faction.islands.contains(factionKeyxx)) {
               long newCapital = pickCapital(factionStorage, islandStorage, faction, factionKeyxx);
               if (newCapital != factionKeyxx) {
                  TaovIslandUtils.migrateFactionAllies(level, faction, newCapital);
                  factionStorage.remove(factionKeyxx);
                  faction.factionId = newCapital;
                  factionStorage.put(newCapital, faction);

                  for (Long member : faction.islands) {
                     TaovIslandStatsData island = islandStorage.get(member);
                     if (island != null) {
                        island.faction = newCapital;
                     }
                  }

                  TaovNetworks.syncFactionRemove(factionKeyxx);
                  capital = newCapital;
                  migratedCapitals++;
               }
            }

            for (Long memberx : faction.islands) {
               TaovIslandStatsData island = islandStorage.get(memberx);
               if (island != null) {
                  boolean shouldBeCapital = memberx == capital;
                  if (island.isCapital != shouldBeCapital) {
                     island.isCapital = shouldBeCapital;
                     fixedCapitalFlags++;
                  }
               }
            }
         }
      }

      ObjectIterator var38 = factionStorage.getMap().values().iterator();

      while (var38.hasNext()) {
         TaovFactionData faction = (TaovFactionData)var38.next();
         String metropolitan = null;

         for (Entry<String, IslandPlayerRelationData> entry : faction.playerRelations.entrySet()) {
            IslandPlayerRelationData relation = entry.getValue();
            if (relation.isMetropolitan) {
               if (metropolitan == null) {
                  metropolitan = entry.getKey();
                  relation.isAlly = true;
               } else {
                  relation.isMetropolitan = false;
                  demotedMetropolitans++;
               }
            }
         }

         faction.hasMetropolitan = metropolitan != null;
      }

      List<TaovFactionData> factions = new ArrayList<>(factionStorage.getMap().values());
      factions.sort(Comparator.comparingLong(f -> f.factionId));
      Set<String> teamKeys = new LinkedHashSet<>(playerStorage.getMap().keySet());

      for (TaovFactionData faction : factions) {
         teamKeys.addAll(faction.playerRelations.keySet());
      }

      for (String teamKey : teamKeys) {
         TaovPlayerStatsData playerData = playerStorage.get(teamKey);
         boolean changed = false;
         TaovFactionData metropolitanOf = null;
         TaovFactionData allyOf = null;

         for (TaovFactionData faction : factions) {
            IslandPlayerRelationData relation = faction.playerRelations.get(teamKey);
            if (relation != null) {
               boolean pointedAt = playerData != null && playerData.allied && playerData.allyFactionId == faction.factionId;
               if (relation.isMetropolitan) {
                  if (metropolitanOf == null || pointedAt) {
                     metropolitanOf = faction;
                  }
               } else if (relation.isAlly && (allyOf == null || pointedAt)) {
                  allyOf = faction;
               }
            }
         }

         TaovFactionData chosen = metropolitanOf != null ? metropolitanOf : allyOf;
         boolean metropolitan = metropolitanOf != null;
         if (chosen == null && playerData != null && playerData.allied && factionStorage.contains(playerData.allyFactionId)) {
            chosen = factionStorage.get(playerData.allyFactionId);
            metropolitan = playerData.isMetropolitan && !chosen.hasMetropolitan;
         }

         for (TaovFactionData factionx : factions) {
            IslandPlayerRelationData relation = factionx.playerRelations.get(teamKey);
            if (relation != null && factionx != chosen && (relation.isAlly || relation.isMetropolitan)) {
               relation.isAlly = false;
               relation.isMetropolitan = false;
               changed = true;
            }
         }

         if (chosen != null) {
            IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(chosen, teamKey);
            if (!relation.isAlly || relation.isMetropolitan != metropolitan) {
               changed = true;
            }

            relation.isAlly = true;
            relation.isMetropolitan = metropolitan;
            if (playerData == null) {
               playerData = playerStorage.getOrCreate(teamKey);
            }
         }

         if (playerData != null) {
            boolean allied = chosen != null;
            long allyFactionId = allied ? chosen.factionId : 0L;
            if (playerData.allied != allied || playerData.allyFactionId != allyFactionId || playerData.isMetropolitan != metropolitan) {
               changed = true;
            }

            playerData.allied = allied;
            playerData.allyFactionId = allyFactionId;
            playerData.isMetropolitan = metropolitan;
         }

         if (changed) {
            fixedTeams++;
         }
      }

      for (TaovFactionData factionxx : factions) {
         boolean hasMetropolitan = false;

         for (IslandPlayerRelationData relationx : factionxx.playerRelations.values()) {
            if (relationx.isMetropolitan) {
               hasMetropolitan = true;
               break;
            }
         }

         factionxx.hasMetropolitan = hasMetropolitan;
      }

      ObjectIterator var54 = factionStorage.getMap().values().iterator();

      while (var54.hasNext()) {
         TaovFactionData factionxx = (TaovFactionData)var54.next();
         TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(factionxx));
      }

      factionStorage.m_77762_();
      islandStorage.m_77762_();
      playerStorage.m_77762_();
      return sendCommandFeedback(
         source,
         String.format(
            "correct-all-islands: checked %d islands / %d factions\n  faction keys fixed: %d, dangling island refs: %d, island lists rebuilt: %d\n  factions removed: %d, factions created: %d\n  capitals migrated: %d, capital flags fixed: %d\n  extra metropolitans demoted: %d, team bonds fixed: %d\n  islands stored under a key that is not their position: %d",
            islandKeys.length,
            factionKeys.length,
            fixedFactionKeys,
            danglingIslandRefs,
            fixedMembership,
            removedFactions,
            createdFactions,
            migratedCapitals,
            fixedCapitalFlags,
            demotedMetropolitans,
            fixedTeams,
            misplacedIslands
         )
      );
   }

   private static Map<Long, List<Long>> collectFactionMembers(TaovIslandStatsStorage islandStorage, long[] islandKeys) {
      Map<Long, List<Long>> members = new HashMap<>();

      for (long islandKey : islandKeys) {
         TaovIslandStatsData island = islandStorage.get(islandKey);
         if (island != null) {
            members.computeIfAbsent(island.faction, k -> new ArrayList<>()).add(islandKey);
         }
      }

      return members;
   }

   private static int rebuildFactionMembership(TaovFactionStorage factionStorage, Map<Long, List<Long>> members) {
      int changed = 0;

      for (long factionKey : factionStorage.getMap().keySet().toLongArray()) {
         TaovFactionData faction = factionStorage.get(factionKey);
         if (faction != null) {
            List<Long> actual = members.getOrDefault(factionKey, new ArrayList<>());
            if (!faction.islands.equals(actual)) {
               faction.islands = new ArrayList<>(actual);
               changed++;
            }
         }
      }

      return changed;
   }

   private static long pickCapital(TaovFactionStorage factionStorage, TaovIslandStatsStorage islandStorage, TaovFactionData faction, long currentKey) {
      long fallback = currentKey;

      for (Long member : faction.islands) {
         if (member != null) {
            TaovFactionData occupant = factionStorage.get(member);
            if (occupant == null || occupant == faction) {
               TaovIslandStatsData island = islandStorage.get(member);
               if (island != null) {
                  if (island.isCapital) {
                     return member;
                  }

                  if (fallback == currentKey) {
                     fallback = member;
                  }
               }
            }
         }
      }

      return fallback;
   }

   private static void setPlayerMetropolitan(TaovFactionData faction, String playerKey, TaovPlayerStatsData playerData, boolean metropolitan) {
      IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, playerKey);
      relation.isMetropolitan = metropolitan;
      relation.isAlly = metropolitan;
      faction.hasMetropolitan = metropolitan;
      playerData.isMetropolitan = metropolitan;
      playerData.allied = metropolitan;
      playerData.allyFactionId = metropolitan ? faction.factionId : 0L;
   }

   private static int exportImproperResistance(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      ServerLevel level = source.m_81372_();
      BlockPos probe = BlockPos.f_121853_;
      boolean details = BoolArgumentType.getBool(context, "details");
      boolean either = BoolArgumentType.getBool(context, "either");
      JsonArray blocks = new JsonArray();

      for (Entry<ResourceKey<Block>, Block> entry : BuiltInRegistries.f_256975_.m_6579_()) {
         Block block = entry.getValue();
         BlockState state = block.m_49966_();
         double explosionResistance = (double)block.m_7325_();

         double toughness;
         try {
            toughness = BlockArmorPropertiesHandler.getProperties(state).toughness(level, state, probe, true);
         } catch (Exception var17) {
            TaovMod.LOGGER.warn("Failed to read toughness of {}", entry.getKey().m_135782_(), var17);
            continue;
         }

         if (either ? !(explosionResistance <= 100.0) || !(toughness <= 100.0) : !(explosionResistance <= 100.0) && !(toughness <= 100.0)) {
            if (details) {
               JsonObject record = new JsonObject();
               record.addProperty("name", entry.getKey().m_135782_().toString());
               record.addProperty("explosion_resistance", explosionResistance);
               record.addProperty("toughness", toughness);
               blocks.add(record);
            } else {
               blocks.add(entry.getKey().m_135782_() + "");
            }
         }
      }

      JsonObject root = new JsonObject();
      root.addProperty("threshold", 100.0);
      root.addProperty("count", blocks.size());
      root.add("blocks", blocks);
      Path out = level.m_7654_().m_6237_().toPath().resolve("improperResistanceBlock.json");

      try {
         Files.writeString(out, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root), StandardCharsets.UTF_8);
      } catch (IOException var16) {
         TaovMod.LOGGER.error("Failed to export improper resistance blocks", var16);
         source.m_81352_(Component.m_237113_("Failed to export improper resistance blocks: " + var16.getMessage()));
         return 0;
      }

      return sendCommandFeedback(source, "Exported " + blocks.size() + " improper resistance blocks to " + out);
   }

   private static int sendCommandFeedback(CommandSourceStack source, String message) {
      source.m_288197_(() -> Component.m_237113_(message), false);
      return 1;
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent event) {
      register(event.getDispatcher());
   }
}
