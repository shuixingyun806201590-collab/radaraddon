package com.verr1.taov.foundation.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.verr1.taov.foundation.client.hud.objects.ShipDistanceGuiObject;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

@EventBusSubscriber(
   modid = "taov_core",
   value = {Dist.CLIENT},
   bus = Bus.FORGE
)
public class TaovClientCommand {
   private static LiteralArgumentBuilder<CommandSourceStack> lt(String name) {
      return LiteralArgumentBuilder.literal(name);
   }

   private static <T> RequiredArgumentBuilder<CommandSourceStack, T> arg(String name, ArgumentType<T> type) {
      return RequiredArgumentBuilder.argument(name, type);
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register((LiteralArgumentBuilder)lt("taov-client").then(lt("test-0").executes(TaovClientCommand::testShipDistance)));
   }

   public static int testShipDistance(CommandContext<CommandSourceStack> context) {
      ShipDistanceGuiObject.test();
      return 1;
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent event) {
      register(event.getDispatcher());
   }
}
