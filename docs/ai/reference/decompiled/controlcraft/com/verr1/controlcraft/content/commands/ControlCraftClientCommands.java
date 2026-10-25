/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.brigadier.CommandDispatcher
 *  com.mojang.brigadier.arguments.ArgumentType
 *  com.mojang.brigadier.arguments.IntegerArgumentType
 *  com.mojang.brigadier.builder.LiteralArgumentBuilder
 *  com.mojang.brigadier.builder.RequiredArgumentBuilder
 *  com.mojang.brigadier.context.CommandContext
 *  net.minecraft.commands.CommandSourceStack
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.entity.Entity
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.event.RegisterCommandsEvent
 *  net.minecraftforge.eventbus.api.SubscribeEvent
 *  net.minecraftforge.fml.common.Mod$EventBusSubscriber
 *  net.minecraftforge.fml.common.Mod$EventBusSubscriber$Bus
 *  org.joml.Vector3d
 */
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
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3d;

@Mod.EventBusSubscriber(modid="vscontrolcraft", value={Dist.CLIENT}, bus=Mod.EventBusSubscriber.Bus.FORGE)
public class ControlCraftClientCommands {
    private static LiteralArgumentBuilder<CommandSourceStack> lt(String name) {
        return LiteralArgumentBuilder.literal((String)name);
    }

    private static <T> RequiredArgumentBuilder<CommandSourceStack, T> arg(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument((String)name, type);
    }

    private static int countCacheCommand(CommandContext<CommandSourceStack> context) {
        ((CommandSourceStack)context.getSource()).m_288197_(() -> Component.m_237113_((String)("" + CameraClientChunkCacheExtension.size())), false);
        return 1;
    }

    public static void registerClientCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)ControlCraftClientCommands.lt("controlcraft").then(ControlCraftClientCommands.lt("debug-chunk-cache-size").executes(ControlCraftClientCommands::countCacheCommand))).then(ControlCraftClientCommands.lt("debug-set-dubins-start").executes(ControlCraftClientCommands::setDubinsStartCommand))).then(ControlCraftClientCommands.lt("debug-set-dubins-end").executes(ControlCraftClientCommands::setDubinsEndCommand))).then(ControlCraftClientCommands.lt("debug-set-dubins-radius").then(ControlCraftClientCommands.arg("radius", IntegerArgumentType.integer()).executes(ControlCraftClientCommands::setDubinsRadiusCommand))));
    }

    private static int setDubinsRadiusCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        int radius = (Integer)context.getArgument("radius", Integer.class);
        Entity player = source.m_81373_();
        if (player == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set neglect a block!"));
            return 0;
        }
        return 1;
    }

    private static int setDubinsStartCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        Entity player = source.m_81373_();
        if (player == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set neglect a block!"));
            return 0;
        }
        Vector3d start = ValkyrienSkies.toJOML(player.m_146892_());
        Vector3d startHeading = ValkyrienSkies.toJOML(player.m_20252_(1.0f));
        return 1;
    }

    private static int setDubinsEndCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        Entity player = source.m_81373_();
        if (player == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set neglect a block!"));
            return 0;
        }
        Vector3d start = ValkyrienSkies.toJOML(player.m_146892_());
        Vector3d startHeading = ValkyrienSkies.toJOML(player.m_20252_(1.0f));
        return 1;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        ControlCraftClientCommands.registerClientCommands((CommandDispatcher<CommandSourceStack>)event.getDispatcher());
    }
}

