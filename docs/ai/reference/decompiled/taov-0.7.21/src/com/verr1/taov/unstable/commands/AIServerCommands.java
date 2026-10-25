package com.verr1.taov.unstable.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.TaovServer;
import com.verr1.taov.events.game_events.AIConfigReloadEvent;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.management.AIPool;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.joml.Quaterniond;
import org.valkyrienskies.core.api.ships.ServerShip;

@EventBusSubscriber(
   modid = "taov_core",
   bus = Bus.FORGE
)
public class AIServerCommands {
   private static LiteralArgumentBuilder<CommandSourceStack> lt(String name) {
      return LiteralArgumentBuilder.literal(name);
   }

   private static <T> RequiredArgumentBuilder<CommandSourceStack, T> arg(String name, ArgumentType<T> type) {
      return RequiredArgumentBuilder.argument(name, type);
   }

   private static int reloadCommand(CommandContext<CommandSourceStack> context) {
      AIServer.SCHEMATICS_MANAGER.reload();
      ((CommandSourceStack)context.getSource()).m_288197_(() -> Component.m_237113_("Reloaded AI schematics."), false);
      return 1;
   }

   private static int reloadConfigsCommand(CommandContext<CommandSourceStack> context) {
      AIServer.AIR_CONFIGS.reload(((CommandSourceStack)context.getSource()).m_81377_());
      AIServer.NAVAL_CONFIGS.reload(((CommandSourceStack)context.getSource()).m_81377_());
      int airLoadedCount = AIServer.AIR_CONFIGS.loadedCount();
      int navalLoadedCount = AIServer.NAVAL_CONFIGS.loadedCount();
      ((CommandSourceStack)context.getSource())
         .m_288197_(() -> Component.m_237113_("Reloaded AI config profiles: air=" + airLoadedCount + ", naval=" + navalLoadedCount + "."), false);
      TaovServer.GAME_EVENT_BUS.fireEvent(new AIConfigReloadEvent());
      return 1;
   }

   private static int debugSaveSchematicCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      String namespace = (String)context.getArgument("namespace", String.class);
      String name = (String)context.getArgument("name", String.class);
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
               AIServer.SCHEMATICS_MANAGER.createSchematicsAsync(pos, ship, namespace, name);
               return 1;
            }
         } else {
            return 0;
         }
      }
   }

   private static int debugRepairShipCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      String namespace = (String)context.getArgument("namespace", String.class);
      String name = (String)context.getArgument("name", String.class);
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
               AISchematic schematic = AIServer.SCHEMATICS_MANAGER.getLoaded(new SchematicKey(namespace, name));
               if (schematic == null) {
                  source.m_81352_(Component.m_237113_("No schematic found with the given namespace and name!"));
                  return 0;
               } else {
                  schematic.repairAt(pos.pos(), player.m_284548_());
                  return 1;
               }
            }
         } else {
            return 0;
         }
      }
   }

   private static int debugSpawnCommand(CommandContext<CommandSourceStack> context) {
      Vec3 position = Vec3Argument.m_120844_(context, "coordinate");
      String namespace = (String)context.getArgument("namespace", String.class);
      String name = (String)context.getArgument("name", String.class);
      AISpawnResult result = AIServer.MANAGER.spawn(new SchematicKey(namespace, name), ValkyrienSkies.toJOML(position), new Quaterniond());
      Optional<ServerShip> generatedShip = AIServer.MANAGER.getShipOf(result.id);
      if (generatedShip.isPresent()) {
         AIBlockNetwork network = AIBlockNetwork.get(generatedShip.get());
         if (network != null) {
            AIVehicleBlackboard blackboard = AIVehicleBlackboard.getDefault();
            blackboard.name = name;
            blackboard.namespace = namespace;
            network.getAttachedData().set(TaovAISpawningUtils.AI_INFO, blackboard);
            result.status = AISpawnResult.Status.SUCCESS;
         }
      }

      return 1;
   }

   private static int setYardPositionCommand(CommandContext<CommandSourceStack> context) {
      Vec3 position = Vec3Argument.m_120844_(context, "coordinate");
      AIServer.MANAGER.setYardPosition(position.f_82479_, position.f_82480_, position.f_82481_);
      return 1;
   }

   private static int debugDiscardCommand(CommandContext<CommandSourceStack> context) {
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
               AIServer.MANAGER.discard(ship.getId());
               return 1;
            }
         } else {
            return 0;
         }
      }
   }

   private static int remassCommand(CommandContext<CommandSourceStack> context) {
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
               AIPool.remass(player.m_284548_(), ship);
               source.m_243053_(Component.m_237113_("remass to: " + ship.getInertiaData().getMass()));
               return 1;
            }
         } else {
            return 0;
         }
      }
   }

   private static int debugDiscardAllCommand(CommandContext<CommandSourceStack> context) {
      AIServer.MANAGER.resetAlive();
      return 1;
   }

   private static int debugResetCommand(CommandContext<CommandSourceStack> context) {
      AIServer.MANAGER.reset();
      return 1;
   }

   private static int debugResetEnemyCommand(CommandContext<CommandSourceStack> context) {
      AIServer.MANAGER.resetEnemy();
      return 1;
   }

   private static int debugJoinPollCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      String namespace = (String)context.getArgument("namespace", String.class);
      String name = (String)context.getArgument("name", String.class);
      AIServer.MANAGER.joinPool(new SchematicKey(namespace, name), source.m_81372_());
      return 1;
   }

   private static int listAllAICommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      source.m_288197_(() -> Component.m_237113_(AIServer.MANAGER.listAllAI().toString()), false);
      return 1;
   }

   private static int listAvailableAICommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      source.m_288197_(() -> Component.m_237113_(AIServer.MANAGER.listAvailableAI().toString()), false);
      return 1;
   }

   public static void registerServerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)lt(
                                             "cai"
                                          )
                                          .then(
                                             ((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)lt("debug")
                                                            .then(
                                                               lt("save-schematic")
                                                                  .then(
                                                                     arg("namespace", StringArgumentType.string())
                                                                        .then(
                                                                           arg("name", StringArgumentType.string())
                                                                              .executes(AIServerCommands::debugSaveSchematicCommand)
                                                                        )
                                                                  )
                                                            ))
                                                         .then(lt("list-ai").executes(AIServerCommands::listAllAICommand)))
                                                      .then(lt("list-pool-ai").executes(AIServerCommands::listAvailableAICommand)))
                                                   .then(
                                                      lt("rewind")
                                                         .then(
                                                            arg("namespace", StringArgumentType.string())
                                                               .then(
                                                                  arg("name", StringArgumentType.string()).executes(AIServerCommands::debugRepairShipCommand)
                                                               )
                                                         )
                                                   ))
                                                .then(lt("remass").executes(AIServerCommands::remassCommand))
                                          ))
                                       .then(
                                          lt("spawn")
                                             .then(
                                                arg("namespace", StringArgumentType.string())
                                                   .suggests(SchematicSuggestion.NAMESPACE_SUGGESTIONS)
                                                   .then(
                                                      arg("name", StringArgumentType.string())
                                                         .suggests(SchematicSuggestion.NAME_SUGGESTIONS)
                                                         .then(arg("coordinate", Vec3Argument.m_120841_()).executes(AIServerCommands::debugSpawnCommand))
                                                   )
                                             )
                                       ))
                                    .then(lt("kill").executes(AIServerCommands::debugDiscardCommand)))
                                 .then(lt("kill-all").executes(AIServerCommands::debugResetCommand)))
                              .then(lt("kill-alive").executes(AIServerCommands::debugDiscardAllCommand)))
                           .then(lt("kill-enemy").executes(AIServerCommands::debugResetEnemyCommand)))
                        .then(
                           lt("join")
                              .then(
                                 arg("namespace", StringArgumentType.string())
                                    .suggests(SchematicSuggestion.NAMESPACE_SUGGESTIONS)
                                    .then(
                                       arg("name", StringArgumentType.string())
                                          .suggests(SchematicSuggestion.NAME_SUGGESTIONS)
                                          .executes(AIServerCommands::debugJoinPollCommand)
                                    )
                              )
                        ))
                     .then(lt("set-yard").then(arg("coordinate", Vec3Argument.m_120841_()).executes(AIServerCommands::setYardPositionCommand))))
                  .then(lt("reload-schematics").executes(AIServerCommands::reloadCommand)))
               .then(lt("reload-configs").executes(AIServerCommands::reloadConfigsCommand)))
            .requires(csc -> csc.m_6761_(2))
      );
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent event) {
      registerServerCommands(event.getDispatcher());
   }
}
