package com.verr1.controlcraft.content.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.items.CircuitCompilerItem;
import com.verr1.controlcraft.content.items.LuaCompilerItem;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.Circuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.CircuitDebugger;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.CimulinkLua;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.PlantProxy;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.packaged.CircuitLinkPort;
import com.verr1.controlcraft.foundation.data.ShipHitResult;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.managers.ConstraintCenter;
import com.verr1.controlcraft.foundation.managers.PeripheralNetwork;
import com.verr1.controlcraft.foundation.network.packets.specific.CodeUploadRequestPacket;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftAttachments;
import com.verr1.controlcraft.registry.ControlCraftItems;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.ClipUtils;
import com.verr1.controlcraft.utils.ConstraintClusterUtil;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.jse.JsePlatform;

@EventBusSubscriber(
   modid = "vscontrolcraft",
   bus = Bus.FORGE
)
public class ControlCraftServerCommands {
   private static LiteralArgumentBuilder<CommandSourceStack> lt(String name) {
      return LiteralArgumentBuilder.literal(name);
   }

   private static <T> RequiredArgumentBuilder<CommandSourceStack, T> arg(String name, ArgumentType<T> type) {
      return RequiredArgumentBuilder.argument(name, type);
   }

   private static void clearAllAttachments() {
      ControlCraftServer.INSTANCE
         .m_129785_()
         .forEach(
            lvl -> ValkyrienSkies.getShipWorld(lvl)
                  .getAllShips()
                  .forEach(
                     s -> Arrays.stream(ControlCraftAttachments.values())
                           .map(ControlCraftAttachments::getClazz)
                           .filter(c -> s.getAttachment(c) != null)
                           .forEach(c -> s.saveAttachment(c, null))
                  )
         );
   }

   private static int saveAllConstraintsCommand(CommandContext<CommandSourceStack> $) {
      ConstraintCenter.saveAll();
      return 1;
   }

   private static int freeCommand(CommandContext<CommandSourceStack> context) {
      String name = (String)context.getArgument("name", String.class);
      long protocol = (Long)context.getArgument("protocol", Long.class);
      ControlCraftServer.CC_NETWORK.free(new PeripheralNetwork.PeripheralKey(protocol, name));
      return 1;
   }

   private static int testLuaj(CommandContext<CommandSourceStack> context) {
      Globals globals = JsePlatform.standardGlobals();
      LuaValue chunk = globals.load("print('Hello from Lua!')");
      chunk.call();
      return 1;
   }

   private static int circuitThreadCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      boolean bl = (Boolean)context.getArgument("physics", Boolean.class);
      BlockLinkPort.RUN_AT_PHYSICS_THREAD = bl;
      source.m_288197_(
         bl ? () -> Component.m_237113_("Circuit thread is set to physics thread.") : () -> Component.m_237113_("Circuit thread is set to main thread."), false
      );
      return 1;
   }

   private static int observeCircuitCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set neglect a block!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         if (player.m_19907_(5.0, 1.0F, false) instanceof BlockHitResult bht) {
            BlockLinkPort.of(WorldBlockPos.of(player.m_284548_(), bht.m_82425_())).filter(blp -> blp instanceof CircuitLinkPort).ifPresentOrElse(blp -> {
               if (blp.__raw() instanceof PlantProxy circuitProxy) {
                  if (circuitProxy.plant() instanceof Circuit circuit) {
                     CircuitDebugger debugger = new CircuitDebugger(circuit);
                     List<String> connections = debugger.printConnectionsAsString();
                     connections.forEach(s -> source.m_288197_(() -> Component.m_237113_(s), false));
                     debugger.printConnections();
                  } else {
                     source.m_81352_(Component.m_237113_("This should not happen, report this to https://github.com/Rew1nd-dev/Control-Craft/issues"));
                  }
               }
            }, () -> source.m_81352_(Component.m_237113_("BlockLinkPort Not Found")));
            return 1;
         } else {
            source.m_81352_(Component.m_237113_("No block Found in your vicinity"));
            return 0;
         }
      }
   }

   private static int countFPCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set neglect a block!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         List<? extends Player> fps = player.m_9236_().m_6907_().stream().filter(FakePlayer.class::isInstance).toList();
         source.m_288197_(() -> Component.m_237113_("There are " + fps.size() + " fake players in the world."), false);
         fps.forEach(fp -> source.m_288197_(() -> Component.m_237113_("Position: " + fp.m_20182_()), false));
         return 1;
      }
   }

   public static int inputCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      int index = (Integer)context.getArgument("portId", Integer.class);
      double value = (Double)context.getArgument("value", Double.class);
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set neglect a block!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         if (player.m_19907_(5.0, 1.0F, false) instanceof BlockHitResult bht) {
            BlockLinkPort.of(WorldBlockPos.of(player.m_284548_(), bht.m_82425_())).ifPresentOrElse(blp -> {
               blp.input(blp.in(index), value);
               BlockLinkPort.propagateCombinational(new BlockLinkPort.PropagateContext(), blp);
            }, () -> source.m_81352_(Component.m_237113_("BlockLinkPort Not Found")));
            return 1;
         } else {
            source.m_81352_(Component.m_237113_("No block Found in your vicinity"));
            return 0;
         }
      }
   }

   public static int outputCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      int index = (Integer)context.getArgument("portId", Integer.class);
      double value = (Double)context.getArgument("value", Double.class);
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set neglect a block!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         if (player.m_19907_(5.0, 1.0F, false) instanceof BlockHitResult bht) {
            BlockLinkPort.of(WorldBlockPos.of(player.m_284548_(), bht.m_82425_())).ifPresentOrElse(blp -> {
               blp.__raw().updateOutput(index, value);
               BlockLinkPort.propagateCombinational(new BlockLinkPort.PropagateContext(), blp);
            }, () -> source.m_81352_(Component.m_237113_("BlockLinkPort Not Found")));
            return 1;
         } else {
            source.m_81352_(Component.m_237113_("No block Found in your vicinity"));
            return 0;
         }
      }
   }

   public static int saveCircuitCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      String saveName = (String)context.getArgument("saveName", String.class);
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set save a circuit!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ItemStack stack = player.m_21120_(InteractionHand.MAIN_HAND);
         if (!stack.m_150930_((Item)ControlCraftItems.CIRCUIT_COMPILER.get())) {
            source.m_81352_(Component.m_237113_("No compiler found in your main hand"));
            return 0;
         } else {
            CircuitCompilerItem.save(saveName, stack);
            return 1;
         }
      }
   }

   public static int loadCircuitCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      String saveName = (String)context.getArgument("saveName", String.class);
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set save a circuit!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ItemStack stack = player.m_7500_() ? ControlCraftItems.CIRCUIT_COMPILER.asStack() : player.m_21120_(InteractionHand.MAIN_HAND);
         if (!stack.m_150930_((Item)ControlCraftItems.CIRCUIT_COMPILER.get())) {
            source.m_81352_(Component.m_237113_("No compiler found in your main hand"));
            return 0;
         } else {
            try {
               CircuitCompilerItem.load(player.m_7755_().getString(), saveName, stack);
               stack.m_41714_(Component.m_237113_(saveName));
               if (player.m_7500_()) {
                  player.m_36176_(stack, false);
               } else {
                  player.m_21008_(InteractionHand.MAIN_HAND, stack);
               }

               source.m_288197_(() -> Component.m_237113_("Circuit load successful with size: " + (double)stack.m_41784_().m_263179_() / 1000.0 + " KB"), false);
            } catch (IOException var6) {
               source.m_81352_(Component.m_237113_("circuit is missing, please upload..."));
            } catch (Exception var7) {
               source.m_81352_(Component.m_237113_("Failed to load circuit: " + var7.getMessage()));
               ControlCraft.LOGGER.error("Failed to load circuit: " + var7.getMessage(), var7);
               return 0;
            }

            return 1;
         }
      }
   }

   public static int uploadCircuitCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      String saveName = (String)context.getArgument("saveName", String.class);
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set save a circuit!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         CodeUploadRequestPacket p = new CodeUploadRequestPacket(saveName, CodeUploadRequestPacket.Type.CIRCUIT);
         ControlCraftPackets.sendToPlayer(p, player);
         return 1;
      }
   }

   public static int dumpProfiler(CommandContext<CommandSourceStack> context) {
      return 1;
   }

   public static int startProfiler(CommandContext<CommandSourceStack> context) {
      return 1;
   }

   public static int stopProfiler(CommandContext<CommandSourceStack> context) {
      return 1;
   }

   public static int loadLuaCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      String saveName = (String)context.getArgument("saveName", String.class);
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set save a circuit!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         ItemStack stack = player.m_7500_() ? ControlCraftItems.LUA_COMPILER.asStack() : player.m_21120_(InteractionHand.MAIN_HAND);
         if (!stack.m_150930_((Item)ControlCraftItems.LUA_COMPILER.get())) {
            source.m_81352_(Component.m_237113_("No compiler found in your main hand"));
            return 0;
         } else {
            try {
               LuaCompilerItem.load(player.m_7755_().getString(), saveName, stack);
               stack.m_41714_(Component.m_237113_(saveName));
               if (player.m_7500_()) {
                  player.m_36176_(stack, false);
               } else {
                  player.m_21008_(InteractionHand.MAIN_HAND, stack);
               }

               source.m_288197_(() -> Component.m_237113_("Circuit load successful with size: " + (double)stack.m_41784_().m_263179_() / 1000.0 + " KB"), false);
            } catch (IOException var6) {
               source.m_81352_(Component.m_237113_("lua is missing, please upload..."));
            } catch (Exception var7) {
               source.m_81352_(Component.m_237113_("Failed to load lua: " + var7.getMessage()));
               ControlCraft.LOGGER.error("Failed to load lua: " + var7.getMessage(), var7);
               return 0;
            }

            return 1;
         }
      }
   }

   public static int loadLookedComputerLuaCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      String saveName = (String)context.getArgument("saveName", String.class);
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to load lua into a computer!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         if (player.m_19907_(8.0, 1.0F, false) instanceof BlockHitResult bht) {
            return BlockEntityGetter.getLevelBlockEntityAt(player.m_284548_(), bht.m_82425_(), ComputerBlockEntity.class).map(computer -> {
               try {
                  String code = LuaCompilerItem.loadCode(player.m_7755_().getString(), saveName);
                  computer.loadCode(code);
                  computer.m_6596_();
                  source.m_288197_(() -> Component.m_237113_("Loaded lua '" + saveName + "' into computer at " + bht.m_82425_().m_123344_()), false);
                  return 1;
               } catch (IOException var6) {
                  source.m_81352_(Component.m_237113_("Lua not found: " + var6.getMessage()));
                  return 0;
               } catch (Exception var7) {
                  source.m_81352_(Component.m_237113_("Failed to load lua into computer: " + var7.getMessage()));
                  ControlCraft.LOGGER.error("Failed to load lua into looked computer: " + var7.getMessage(), var7);
                  return 0;
               }
            }).orElseGet(() -> {
               source.m_81352_(Component.m_237113_("The block you are looking at is not a computer."));
               return 0;
            });
         } else {
            source.m_81352_(Component.m_237113_("No block found in your sight."));
            return 0;
         }
      }
   }

   public static int uploadLuaCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      String saveName = (String)context.getArgument("saveName", String.class);
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set save a circuit!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         CodeUploadRequestPacket p = new CodeUploadRequestPacket(saveName, CodeUploadRequestPacket.Type.LUACUIT);
         ControlCraftPackets.sendToPlayer(p, player);
         return 1;
      }
   }

   public static int stepCimulinkCommand(CommandContext<CommandSourceStack> context) {
      try {
         BlockLinkPort.preMainTick();
         BlockLinkPort.postMainTick();
      } catch (Exception var2) {
         ((CommandSourceStack)context.getSource()).m_81352_(Component.m_237113_("An error occurred while stepping the Cimulink: " + var2.getMessage()));
      }

      return 1;
   }

   public static int stepCombinationalCimulinkCommand(CommandContext<CommandSourceStack> context) {
      try {
         BlockLinkPort.preMainTick();
      } catch (Exception var2) {
         ((CommandSourceStack)context.getSource()).m_81352_(Component.m_237113_("An error occurred while stepping the Combinational: " + var2.getMessage()));
      }

      return 1;
   }

   public static int stepTemporalCimulinkCommand(CommandContext<CommandSourceStack> context) {
      try {
         BlockLinkPort.postMainTick();
      } catch (Exception var2) {
         ((CommandSourceStack)context.getSource()).m_81352_(Component.m_237113_("An error occurred while stepping the Temporal: " + var2.getMessage()));
      }

      return 1;
   }

   public static int toggleCimulinkDebugMode(CommandContext<CommandSourceStack> context) {
      BlockLinkPort.DEBUG_STEPPING_MODE = !BlockLinkPort.DEBUG_STEPPING_MODE;
      ((CommandSourceStack)context.getSource())
         .m_288197_(() -> Component.m_237113_("Cimulink debug mode is now " + (BlockLinkPort.DEBUG_STEPPING_MODE ? "enabled" : "disabled")), false);
      return 1;
   }

   public static int getGodLuaMode(CommandContext<CommandSourceStack> context) {
      ((CommandSourceStack)context.getSource())
         .m_288197_(() -> Component.m_237113_("Cimulink god lua mode is currently " + (CimulinkLua.GOD_LUA_MODE ? "enabled" : "disabled")), false);
      return 1;
   }

   public static int setGodLuaMode(CommandContext<CommandSourceStack> context) {
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      CimulinkLua.GOD_LUA_MODE = on;
      ((CommandSourceStack)context.getSource())
         .m_288197_(
            () -> Component.m_237113_(
                  "Cimulink god lua mode is now " + (on ? "enabled" : "disabled") + ". Reload lua scripts to apply the change to newly created environments."
               ),
            true
         );
      return 1;
   }

   public static int debugLookedShipClusterCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      if (source.m_230896_() == null) {
         source.m_81352_(Component.m_237113_("You must be a player to inspect a ship cluster!"));
         return 0;
      } else {
         ServerPlayer player = source.m_230896_();
         Vec3 from = player.m_146892_();
         Vec3 to = from.m_82549_(player.m_20252_(1.0F).m_82490_(256.0));
         AABB clipBox = new AABB(from, to).m_82400_(1.0);
         ShipHitResult hit = ClipUtils.clipShip(from, to, clipBox, 0.1, player.m_284548_(), ship -> true);
         if (hit == null) {
            source.m_81352_(Component.m_237113_("No ship found in your sight."));
            return 0;
         } else {
            long shipId = hit.ship().getId();
            boolean cachedBeforeQuery = ConstraintClusterUtil.CLUSTER_CACHE.asMap().containsKey(Long.valueOf(shipId));
            Set<Long> cluster = ConstraintClusterUtil.cachedClusterOf(shipId);
            String clusterText = cluster.stream().sorted().map(String::valueOf).collect(Collectors.joining(", "));
            source.m_288197_(
               () -> Component.m_237113_("Looked ship id=" + shipId + ", cachedBefore=" + cachedBeforeQuery + ", clusterSize=" + cluster.size()), false
            );
            source.m_288197_(() -> Component.m_237113_("Cluster: [" + clusterText + "]"), false);
            return 1;
         }
      }
   }

   public static int enableCameraTrack(CommandContext<CommandSourceStack> context) {
      boolean on = (Boolean)context.getArgument("on", Boolean.class);
      BlockPropertyConfig._CAMERA_TRACK_CHUNKS = on;
      return 1;
   }

   public static void registerServerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.m_82127_(
                           "controlcraft"
                        )
                        .then(lt("clear-attachment").executes(context -> {
                           clearAllAttachments();
                           return 1;
                        })))
                     .then(
                        lt("free-key")
                           .then(
                              arg("protocol", LongArgumentType.longArg())
                                 .then(arg("name", StringArgumentType.string()).executes(ControlCraftServerCommands::freeCommand))
                           )
                     ))
                  .then(lt("debug-count-fake-player").executes(ControlCraftServerCommands::countFPCommand)))
               .then(lt("save-all-constraints").executes(ControlCraftServerCommands::saveAllConstraintsCommand)))
            .then(lt("cam-track-chunks").then(arg("on", BoolArgumentType.bool()).executes(ControlCraftServerCommands::enableCameraTrack)))
      );
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.m_82127_(
                                                      "cimulink"
                                                   )
                                                   .then(
                                                      lt("in")
                                                         .then(
                                                            arg("portId", IntegerArgumentType.integer())
                                                               .then(
                                                                  arg("value", DoubleArgumentType.doubleArg())
                                                                     .executes(ControlCraftServerCommands::inputCommand)
                                                               )
                                                         )
                                                   ))
                                                .then(
                                                   lt("out")
                                                      .then(
                                                         arg("portId", IntegerArgumentType.integer())
                                                            .then(
                                                               arg("value", DoubleArgumentType.doubleArg()).executes(ControlCraftServerCommands::outputCommand)
                                                            )
                                                      )
                                                ))
                                             .then(
                                                lt("tick-at-physics-thread")
                                                   .then(arg("physics", BoolArgumentType.bool()).executes(ControlCraftServerCommands::circuitThreadCommand))
                                             ))
                                          .then(lt("observe-circuit").executes(ControlCraftServerCommands::observeCircuitCommand)))
                                       .then(
                                          lt("save-circuit")
                                             .then(arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::saveCircuitCommand))
                                       ))
                                    .then(
                                       lt("load-circuit")
                                          .then(arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::loadCircuitCommand))
                                    ))
                                 .then(lt("step").executes(ControlCraftServerCommands::stepCimulinkCommand)))
                              .then(lt("toggle-debug-mode").executes(ControlCraftServerCommands::toggleCimulinkDebugMode)))
                           .then(
                              ((LiteralArgumentBuilder)((LiteralArgumentBuilder)lt("god-lua-mode").requires(source -> source.m_6761_(2)))
                                    .executes(ControlCraftServerCommands::getGodLuaMode))
                                 .then(arg("on", BoolArgumentType.bool()).executes(ControlCraftServerCommands::setGodLuaMode))
                           ))
                        .then(
                           ((LiteralArgumentBuilder)lt("debug-looked-ship-cluster").requires(source -> source.m_6761_(2)))
                              .executes(ControlCraftServerCommands::debugLookedShipClusterCommand)
                        ))
                     .then(lt("load-lua").then(arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::loadLuaCommand))))
                  .then(lt("upload-lua").then(arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::uploadLuaCommand))))
               .then(
                  lt("load-computer-lua").then(arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::loadLookedComputerLuaCommand))
               ))
            .then(lt("upload-circuit").then(arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::uploadCircuitCommand)))
      );
      dispatcher.register((LiteralArgumentBuilder)Commands.m_82127_("luaj").then(lt("test").executes(ControlCraftServerCommands::testLuaj)));
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent event) {
      registerServerCommands(event.getDispatcher());
   }
}
