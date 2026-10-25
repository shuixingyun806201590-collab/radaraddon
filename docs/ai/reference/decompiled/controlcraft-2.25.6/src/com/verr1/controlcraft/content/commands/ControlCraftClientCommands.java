package com.verr1.controlcraft.content.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.verr1.controlcraft.foundation.camera.CameraClientChunkCacheExtension;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.joml.Vector3d;

@EventBusSubscriber(
   modid = "vscontrolcraft",
   value = {Dist.CLIENT},
   bus = Bus.FORGE
)
public class ControlCraftClientCommands {
   private static LiteralArgumentBuilder<CommandSourceStack> lt(String name) {
      return LiteralArgumentBuilder.literal(name);
   }

   private static <T> RequiredArgumentBuilder<CommandSourceStack, T> arg(String name, ArgumentType<T> type) {
      return RequiredArgumentBuilder.argument(name, type);
   }

   private static int countCacheCommand(CommandContext<CommandSourceStack> context) {
      ((CommandSourceStack)context.getSource()).m_288197_(() -> Component.m_237113_(CameraClientChunkCacheExtension.size() + ""), false);
      return 1;
   }

   public static void registerClientCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)lt("controlcraft")
                     .then(lt("debug-chunk-cache-size").executes(ControlCraftClientCommands::countCacheCommand)))
                  .then(lt("debug-set-dubins-start").executes(ControlCraftClientCommands::setDubinsStartCommand)))
               .then(lt("debug-set-dubins-end").executes(ControlCraftClientCommands::setDubinsEndCommand)))
            .then(lt("debug-set-dubins-radius").then(arg("radius", IntegerArgumentType.integer()).executes(ControlCraftClientCommands::setDubinsRadiusCommand)))
      );
   }

   private static int setDubinsRadiusCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      int radius = (Integer)context.getArgument("radius", Integer.class);
      Entity player = source.m_81373_();
      if (player == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set neglect a block!"));
         return 0;
      } else {
         return 1;
      }
   }

   private static int setDubinsStartCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      Entity player = source.m_81373_();
      if (player == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set neglect a block!"));
         return 0;
      } else {
         Vector3d start = ValkyrienSkies.toJOML(player.m_146892_());
         Vector3d startHeading = ValkyrienSkies.toJOML(player.m_20252_(1.0F));
         return 1;
      }
   }

   private static int setDubinsEndCommand(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      Entity player = source.m_81373_();
      if (player == null) {
         source.m_81352_(Component.m_237113_("You must be a player to set neglect a block!"));
         return 0;
      } else {
         Vector3d start = ValkyrienSkies.toJOML(player.m_146892_());
         Vector3d startHeading = ValkyrienSkies.toJOML(player.m_20252_(1.0F));
         return 1;
      }
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent event) {
      registerClientCommands(event.getDispatcher());
   }
}
