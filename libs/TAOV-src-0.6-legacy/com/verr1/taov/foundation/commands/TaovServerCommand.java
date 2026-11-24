package com.verr1.taov.foundation.commands;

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
import com.verr1.taov.TaovServer;
import com.verr1.taov.blocks.ai_air.SharedAIData;
import com.verr1.taov.blocks.ai_air.TaovAirAwareness;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.context.IWorldContext;
import com.verr1.taov.foundation.ai.pathing.TestFinder;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.misc.track.ConstraintClusterUtil;
import com.verr1.taov.mixinduck.IBlockStateDuck;
import com.verr1.taov.mixinduck.IServerChunkCacheDuck;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMinecraftUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import net.shao.shaolib.ShaoLib;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@EventBusSubscriber(
   modid = "taov_core",
   bus = Bus.FORGE
)
public class TaovServerCommand {
   private static LiteralArgumentBuilder<CommandSourceStack> lt(String var0) {
      return LiteralArgumentBuilder.literal(var0);
   }

   private static <T> RequiredArgumentBuilder<CommandSourceStack, T> arg(String var0, ArgumentType<T> var1) {
      return RequiredArgumentBuilder.argument(var0, var1);
   }

   public static void register(CommandDispatcher<CommandSourceStack> var0) {
      LiteralArgumentBuilder var1 = lt("taov");
      var1.then(lt("disable-ai-collisions").executes(TaovServerCommand::disableAICollisions));
      var1.then(lt("track-debug").then(arg("on", BoolArgumentType.bool()).executes(TaovServerCommand::trackDebugRenderInformation)));
      var1.then(lt("ai-debug").then(arg("on", BoolArgumentType.bool()).executes(TaovServerCommand::enableAIDebug)));
      var1.then(lt("set-playerteam-level").then(arg("level", IntegerArgumentType.integer(0, 5)).executes(TaovServerCommand::setPlayerTeamLevel)));
      var1.then(
         lt("set-playerteam-reputation").then(arg("reputation", DoubleArgumentType.doubleArg(0.0, 2.0)).executes(TaovServerCommand::setPlayerTeamReputation))
      );
      var1.then(lt("ai-avoid-proj").then(arg("on", BoolArgumentType.bool()).executes(TaovServerCommand::enableAIAvoidProj)));
      var1.then(lt("mark-ai").then(arg("on", BoolArgumentType.bool()).executes(TaovServerCommand::markAI)));
      var1.then(lt("enable-chunk-track").then(arg("on", BoolArgumentType.bool()).executes(TaovServerCommand::enableChunkTrack)));
      var1.then(lt("chunk-track").executes(TaovServerCommand::trackChunkTick));
      var1.then(lt("ship-chunk-track").executes(TaovServerCommand::trackShipChunks));
      var1.then(lt("tick-chunk-track").executes(TaovServerCommand::trackTickingChunks));
      var1.then(lt("enable-better-exp").then(arg("on", BoolArgumentType.bool()).executes(TaovServerCommand::enableBetterExp)));
      var1.then(lt("enable-spawn-cancel").then(arg("on", BoolArgumentType.bool()).executes(TaovServerCommand::enableSpawnDisable)));
      var1.then(lt("enable-avoid-shooter").then(arg("on", BoolArgumentType.bool()).executes(TaovServerCommand::enableAvoidShooter)));
      var1.then(lt("set-challenge-period").then(arg("challenge", BoolArgumentType.bool()).executes(TaovServerCommand::setChallengePeriod)));
      var1.then(lt("load-vschem").then(arg("name", StringArgumentType.string()).executes(TaovServerCommand::loadVschem)));
      var1.then(lt("disable-cluster-collision").executes(TaovServerCommand::disableClusterCollision));
      var1.then(lt("set-island-in-war").then(arg("war", BoolArgumentType.bool()).executes(TaovServerCommand::setIslandInWar)));
      var1.then(lt("force-reconcile").executes(TaovServerCommand::forceReconcile));
      var1.then(lt("roll-island-attributes").executes(TaovServerCommand::rollAttributes));
      var1.then(
         lt("set-island-friendliness").then(arg("friendliness", DoubleArgumentType.doubleArg(0.0, 1.0)).executes(TaovServerCommand::setIslandFriendliness))
      );
      var1.then(lt("set-island-maxlevel").then(arg("maxlevel", IntegerArgumentType.integer(1, 6)).executes(TaovServerCommand::setIslandMaxLevel)));
      var1.then(lt("set-island-level").then(arg("level", IntegerArgumentType.integer(1, 6)).executes(TaovServerCommand::setIslandLevel)));
      var0.register(var1);
   }

   public static int loadVschem(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         String var3 = (String)var0.getArgument("name", String.class);
         ItemStack var4 = new ItemStack(TaovItems.SCHEMATIC_ITEM);
         var4.m_41784_().m_128359_("vschem", var3);
         var2.m_36176_(var4, true);
         return 1;
      }
   }

   public static int disableClusterCollision(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         List var2 = AIServer.MANAGER.getAllShips();
         ServerPlayer var3 = var1.m_230896_();
         ServerLevel var4 = var3.m_284548_();
         ServerShipWorldCore var5 = VSGameUtilsKt.getShipObjectWorld(var4);

         for (ServerShip var7 : var2) {
            for (Long var10 : ConstraintClusterUtil.clusterOf(var7.getId())) {
               var5.disableCollisionBetweenBodies(var7.getId(), var10);
            }
         }

         return 1;
      }
   }

   public static int enableSpawnDisable(CommandContext<CommandSourceStack> var0) {
      boolean var1 = (Boolean)var0.getArgument("on", Boolean.class);
      CommandSourceStack var2 = (CommandSourceStack)var0.getSource();
      Config.ENABLE_SPAWN_DISABLE = var1;
      return 1;
   }

   public static int trackAILock(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         Map var3 = SharedAIData.AIR.lockMap();
         Map var4 = SharedAIData.NAVAL.lockMap();
         var2.m_213846_(Component.m_237113_("AI Air Lock Map: " + var3));
         var2.m_213846_(Component.m_237113_("AI Naval Lock Map: " + var4));
         return 1;
      }
   }

   public static int trackChunkTick(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         if (var3.m_7726_() instanceof IServerChunkCacheDuck var5) {
            long var6 = var5.taovMod$latestChunkCount();
            long var8 = var5.taovMod$iteratedShipChunkCount();
            var2.m_213846_(Component.m_237113_("Latest chunk tick counts: " + var6 + " iterated ship: " + var8));
         }

         return 1;
      }
   }

   public static int trackTickingChunks(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         if (var3.m_7726_() instanceof IServerChunkCacheDuck var5) {
            long var6 = var5.taovMod$tickChunkCount();
            long var8 = var5.taovMod$tickShipChunkCount();
            var2.m_213846_(Component.m_237113_("Tick chunk counts: " + var6 + " ship: " + var8));
         }

         return 1;
      }
   }

   public static int trackShipChunks(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         if (var3.m_7726_() instanceof IServerChunkCacheDuck var5) {
            long var6 = var5.taovMod$countShipYardChunk();
            var2.m_213846_(Component.m_237113_("Shipyard chunk counts: " + var6));
         }

         return 1;
      }
   }

   public static int enableBetterExp(CommandContext<CommandSourceStack> var0) {
      boolean var1 = (Boolean)var0.getArgument("on", Boolean.class);
      CommandSourceStack var2 = (CommandSourceStack)var0.getSource();
      Config.ENABLE_SHIP_BLOCKING_EXPLOSION = var1;
      return 1;
   }

   public static int enableAvoidShooter(CommandContext<CommandSourceStack> var0) {
      boolean var1 = (Boolean)var0.getArgument("on", Boolean.class);
      CommandSourceStack var2 = (CommandSourceStack)var0.getSource();
      Config.ENABLE_AVOID_SHOOTER = var1;
      return 1;
   }

   public static int markAI(CommandContext<CommandSourceStack> var0) {
      boolean var1 = (Boolean)var0.getArgument("on", Boolean.class);
      CommandSourceStack var2 = (CommandSourceStack)var0.getSource();
      if (var2.m_230896_() == null) {
         var2.m_81352_(Component.m_237113_("You must be a player to perform this command!"));
         return 0;
      } else {
         ServerPlayer var3 = var2.m_230896_();
         if (!(var3.m_19907_(10.0, 1.0F, false) instanceof BlockHitResult var5)) {
            return 0;
         } else {
            WorldBlockPos var6 = WorldBlockPos.of(var3.m_9236_(), var5.m_82425_());
            ServerShip var7 = AIServer.MANAGER.getShipAt(var6).orElse(null);
            if (var7 == null) {
               var2.m_81352_(Component.m_237113_("No ship found at your vicinity!"));
               return 0;
            } else {
               if (var1) {
                  AIServer.MANAGER.markAsAI(var7.getId());
               } else {
                  AIServer.MANAGER.unMarkAI(var7.getId());
               }

               return 1;
            }
         }
      }
   }

   public static int checkResistance(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         if (!(var2.m_19907_(10.0, 1.0F, false) instanceof BlockHitResult var4)) {
            return 0;
         } else {
            BlockPos var5 = var4.m_82425_();
            ServerLevel var6 = var2.m_284548_();
            if (var6.m_8055_(var5) instanceof IBlockStateDuck var8) {
               double var9 = var8.taovmod$modifiedExplosionResistance();
               var2.m_213846_(Component.m_237113_("nerf ratio: " + var9));
            }

            return 1;
         }
      }
   }

   public static int enableChunkTrack(CommandContext<CommandSourceStack> var0) {
      Config.ENABLE_CHUNK_TRACK_DEBUG = (Boolean)var0.getArgument("on", Boolean.class);
      return 1;
   }

   public static int enableAIAvoidProj(CommandContext<CommandSourceStack> var0) {
      TaovAirAwareness.AVOID_PROJECTILES = (Boolean)var0.getArgument("on", Boolean.class);
      return 1;
   }

   public static int enableAIDebug(CommandContext<CommandSourceStack> var0) {
      boolean var1 = (Boolean)var0.getArgument("on", Boolean.class);
      TaovDebugUtils.LOGGER.turn(var1);
      return 1;
   }

   public static int trackDebugRenderInformation(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      boolean var2 = (Boolean)var0.getArgument("on", Boolean.class);
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var3 = var1.m_230896_();
         if (var2) {
            TaovServer.RENDER_DISPATCHER.track(var3);
         } else {
            TaovServer.RENDER_DISPATCHER.detrack(var3);
         }

         return 1;
      }
   }

   public static int detrackDebugRenderInformation(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         TaovServer.RENDER_DISPATCHER.detrack(var2);
         return 1;
      }
   }

   public static int disableAICollisions(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         List var4 = AIServer.MANAGER.getAllShips();
         ServerShipWorldCore var5 = VSGameUtilsKt.getShipObjectWorld(var3);
         AIServer.MANAGER.listAllAI().forEach(var2x -> var4.forEach(var2xx -> var5.disableCollisionBetweenBodies(var2x, var2xx.getId())));
         return 1;
      }
   }

   public static int getClearance(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         int var3 = var2.m_20183_().m_123341_();
         int var4 = var2.m_20183_().m_123343_();
         IWorld var5 = IWorld.ofActual(var2.m_9236_());
         var2.m_213846_(Component.m_237113_("Clearance: " + TaovServer.CLEARANCE_WORKER.getAsync(var3, var4, var5)));
         return 1;
      }
   }

   public static int pathFindInit(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         TestFinder.init(var1.m_230896_().m_284548_());
         return 1;
      }
   }

   public static int pathFindSetStart(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         TestFinder.setStart(BlockPos.m_274446_(var1.m_230896_().m_146892_()));
         return 1;
      }
   }

   public static int pathFindSetEnd(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         TestFinder.setEnd(BlockPos.m_274446_(var1.m_230896_().m_146892_()));
         return 1;
      }
   }

   public static int pathFindStart(CommandContext<CommandSourceStack> var0) {
      TestFinder.start();
      return 1;
   }

   public static int seeDepth(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         int var4 = var2.m_20183_().m_123341_();
         int var5 = var2.m_20183_().m_123343_();
         var2.m_213846_(Component.m_237113_(IWorldContext.depthAt(var4, var5, IWorld.ofLoaded(var3)) + ""));
         var2.m_213846_(Component.m_237113_(IWorldContext.depthAt(var4, var5, IWorld.ofCached(var3, ShaoLib.WORKER)) + ""));
         var2.m_213846_(Component.m_237113_(TaovAISpawningUtils.navalAvailable(var2.m_20183_(), var3) + ""));
         return 1;
      }
   }

   public static int seeGround(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         Vec3 var4 = var2.m_20252_(1.0F);
         Vec3 var5 = var2.m_146892_();
         BlockHitResult var6 = TaovMinecraftUtils.traverseDepth(var3, var5, var4, 64.0, 1.0, 2.0, false);
         double var7 = var6.m_82425_().m_252807_().m_82554_(var5);
         var2.m_213846_(Component.m_237113_(var7 + ""));
         return 1;
      }
   }

   public static int setPlayerTeamLevel(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         int var4 = (Integer)var0.getArgument("level", Integer.class);
         TaovTeamUtils.setPlayerTeamLevel(var2, var3, var4);
         return 1;
      }
   }

   public static int setPlayerTeamReputation(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         double var4 = (Double)var0.getArgument("reputation", Double.class);
         TaovTeamUtils.setPlayerTeamReputation(var2, var3, var4);
         return 1;
      }
   }

   public static int setIslandInWar(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         Optional var4 = TaovIslandUtils.getClosestIsland(var3, var2.m_20183_());
         if (var4.isEmpty()) {
            return 0;
         } else {
            boolean var5 = (Boolean)var0.getArgument("war", Boolean.class);
            TaovIslandStatsData var6 = (TaovIslandStatsData)var4.get();
            if (var5) {
               var6.status = IslandStatus.CONFLICT;
               var6.timeLeft = 20;
            } else {
               var6.status = IslandStatus.NORMAL;
               var6.timeLeft = -1;
            }

            TaovIslandStatsStorage.get(var3).m_77762_();
            return 1;
         }
      }
   }

   public static int forceReconcile(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         Optional var4 = TaovIslandUtils.getClosestIsland(var3, var2.m_20183_());
         if (var4.isEmpty()) {
            return 0;
         } else {
            TaovIslandStatsData var5 = (TaovIslandStatsData)var4.get();
            var5.status = IslandStatus.NORMAL;
            var5.properties.friendliness = 0.5;
            TaovIslandStatsStorage.get(var3).m_77762_();
            return 1;
         }
      }
   }

   public static int rollAttributes(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         Optional var4 = TaovIslandUtils.getClosestIsland(var3, var2.m_20183_());
         if (var4.isEmpty()) {
            return 0;
         } else {
            TaovIslandStatsData var5 = (TaovIslandStatsData)var4.get();
            var5.attributes.attractiveness = 0.3 + Math.random() * 0.5;
            var5.attributes.foodResource = 0.3 + Math.random() * 0.5;
            var5.attributes.oreResource = 0.3 + Math.random() * 0.5;
            TaovIslandStatsStorage.get(var3).m_77762_();
            return 1;
         }
      }
   }

   public static int setIslandFriendliness(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         Optional var4 = TaovIslandUtils.getClosestIsland(var3, var2.m_20183_());
         if (var4.isEmpty()) {
            return 0;
         } else {
            TaovIslandStatsData var5 = (TaovIslandStatsData)var4.get();
            var5.properties.friendliness = (Double)var0.getArgument("friendliness", Double.class);
            TaovIslandStatsStorage.get(var3).m_77762_();
            return 1;
         }
      }
   }

   public static int seeDepthAt(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         int var2 = IntegerArgumentType.getInteger(var0, "x");
         ServerPlayer var3 = var1.m_230896_();
         ServerLevel var4 = var3.m_284548_();
         var3.m_213846_(Component.m_237113_(IWorldContext.depthAt(var2, var2, IWorld.ofLoaded(var4)) + ""));
         var3.m_213846_(Component.m_237113_(IWorldContext.depthAt(var2, var2, IWorld.ofCached(var4, ShaoLib.WORKER)) + ""));
         var3.m_213846_(Component.m_237113_(TaovAISpawningUtils.navalAvailable(new BlockPos(var2, var3.m_20183_().m_123342_(), var2), var4) + ""));
         var3.m_213846_(Component.m_237113_(TaovAISpawningUtils.isPointSolid(new BlockPos(var2, var3.m_20183_().m_123342_(), var2), 3, 4, var4) + ""));
         return 1;
      }
   }

   public static int setChallengePeriod(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         boolean var2 = BoolArgumentType.getBool(var0, "challenge");
         ServerPlayer var3 = var1.m_230896_();
         TaovPlayerStatsStorage var4 = TaovPlayerStatsStorage.get((ServerLevel)var3.m_9236_());
         TaovPlayerStatsData var5 = var4.getOrCreate(TaovTeamUtils.getPlayerDataKey(var3));
         var5.challengePeriod = var2;
         return 1;
      }
   }

   public static int setIslandMaxLevel(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         Optional var4 = TaovIslandUtils.getClosestIsland(var3, var2.m_20183_());
         if (var4.isEmpty()) {
            var1.m_81352_(Component.m_237113_("No island nearby"));
            return 0;
         } else {
            TaovIslandStatsData var5 = (TaovIslandStatsData)var4.get();
            int var6 = (Integer)var0.getArgument("maxlevel", Integer.class);
            var5.attributes.maxLevel = var6;
            TaovIslandStatsStorage.get(var3).m_77762_();
            var1.m_81352_(Component.m_237113_("Set island max level to " + var6));
            return 1;
         }
      }
   }

   public static int setIslandLevel(CommandContext<CommandSourceStack> var0) {
      CommandSourceStack var1 = (CommandSourceStack)var0.getSource();
      if (var1.m_230896_() == null) {
         var1.m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerPlayer var2 = var1.m_230896_();
         ServerLevel var3 = var2.m_284548_();
         Optional var4 = TaovIslandUtils.getClosestIsland(var3, var2.m_20183_());
         if (var4.isEmpty()) {
            var1.m_81352_(Component.m_237113_("No island nearby"));
            return 0;
         } else {
            TaovIslandStatsData var5 = (TaovIslandStatsData)var4.get();
            int var6 = (Integer)var0.getArgument("level", Integer.class);
            var5.properties.islandLevel = var6;
            TaovIslandStatsStorage.get(var3).m_77762_();
            var1.m_81352_(Component.m_237113_("Set island level to " + var6));
            return 1;
         }
      }
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent var0) {
      register(var0.getDispatcher());
   }
}
