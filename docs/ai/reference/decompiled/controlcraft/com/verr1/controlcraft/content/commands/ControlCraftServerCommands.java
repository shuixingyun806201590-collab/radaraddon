/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.brigadier.CommandDispatcher
 *  com.mojang.brigadier.arguments.ArgumentType
 *  com.mojang.brigadier.arguments.BoolArgumentType
 *  com.mojang.brigadier.arguments.DoubleArgumentType
 *  com.mojang.brigadier.arguments.IntegerArgumentType
 *  com.mojang.brigadier.arguments.LongArgumentType
 *  com.mojang.brigadier.arguments.StringArgumentType
 *  com.mojang.brigadier.builder.LiteralArgumentBuilder
 *  com.mojang.brigadier.builder.RequiredArgumentBuilder
 *  com.mojang.brigadier.context.CommandContext
 *  net.minecraft.commands.CommandSourceStack
 *  net.minecraft.commands.Commands
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.InteractionHand
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.AABB
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraft.world.phys.HitResult
 *  net.minecraft.world.phys.Vec3
 *  net.minecraftforge.common.util.FakePlayer
 *  net.minecraftforge.event.RegisterCommandsEvent
 *  net.minecraftforge.eventbus.api.SubscribeEvent
 *  net.minecraftforge.fml.common.Mod$EventBusSubscriber
 *  net.minecraftforge.fml.common.Mod$EventBusSubscriber$Bus
 *  org.luaj.vm2.Globals
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.lib.jse.JsePlatform
 */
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
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.jse.JsePlatform;

@Mod.EventBusSubscriber(modid="vscontrolcraft", bus=Mod.EventBusSubscriber.Bus.FORGE)
public class ControlCraftServerCommands {
    private static LiteralArgumentBuilder<CommandSourceStack> lt(String name) {
        return LiteralArgumentBuilder.literal((String)name);
    }

    private static <T> RequiredArgumentBuilder<CommandSourceStack, T> arg(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument((String)name, type);
    }

    private static void clearAllAttachments() {
        ControlCraftServer.INSTANCE.m_129785_().forEach(lvl -> ValkyrienSkies.getShipWorld(lvl).getAllShips().forEach(s -> Arrays.stream(ControlCraftAttachments.values()).map(ControlCraftAttachments::getClazz).filter(c -> s.getAttachment(c) != null).forEach(c -> s.saveAttachment(c, null))));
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
        boolean bl;
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        BlockLinkPort.RUN_AT_PHYSICS_THREAD = bl = ((Boolean)context.getArgument("physics", Boolean.class)).booleanValue();
        source.m_288197_(bl ? () -> Component.m_237113_((String)"Circuit thread is set to physics thread.") : () -> Component.m_237113_((String)"Circuit thread is set to main thread."), false);
        return 1;
    }

    private static int observeCircuitCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set neglect a block!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        HitResult ht = player.m_19907_(5.0, 1.0f, false);
        if (!(ht instanceof BlockHitResult)) {
            source.m_81352_((Component)Component.m_237113_((String)"No block Found in your vicinity"));
            return 0;
        }
        BlockHitResult bht = (BlockHitResult)ht;
        BlockLinkPort.of(WorldBlockPos.of((Level)player.m_284548_(), bht.m_82425_())).filter(blp -> blp instanceof CircuitLinkPort).ifPresentOrElse(blp -> {
            NamedComponent patt6198$temp = blp.__raw();
            if (!(patt6198$temp instanceof PlantProxy)) {
                return;
            }
            PlantProxy circuitProxy = (PlantProxy)patt6198$temp;
            NamedComponent patt6336$temp = circuitProxy.plant();
            if (!(patt6336$temp instanceof Circuit)) {
                source.m_81352_((Component)Component.m_237113_((String)"This should not happen, report this to https://github.com/Rew1nd-dev/Control-Craft/issues"));
                return;
            }
            Circuit circuit = (Circuit)patt6336$temp;
            CircuitDebugger debugger = new CircuitDebugger(circuit);
            List<String> connections = debugger.printConnectionsAsString();
            connections.forEach(s -> source.m_288197_(() -> Component.m_237113_((String)s), false));
            debugger.printConnections();
        }, () -> source.m_81352_((Component)Component.m_237113_((String)"BlockLinkPort Not Found")));
        return 1;
    }

    private static int countFPCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set neglect a block!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        List<Player> fps = player.m_9236_().m_6907_().stream().filter(FakePlayer.class::isInstance).toList();
        source.m_288197_(() -> Component.m_237113_((String)("There are " + fps.size() + " fake players in the world.")), false);
        fps.forEach(fp -> source.m_288197_(() -> Component.m_237113_((String)("Position: " + String.valueOf(fp.m_20182_()))), false));
        return 1;
    }

    public static int inputCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        int index = (Integer)context.getArgument("portId", Integer.class);
        double value = (Double)context.getArgument("value", Double.class);
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set neglect a block!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        HitResult ht = player.m_19907_(5.0, 1.0f, false);
        if (!(ht instanceof BlockHitResult)) {
            source.m_81352_((Component)Component.m_237113_((String)"No block Found in your vicinity"));
            return 0;
        }
        BlockHitResult bht = (BlockHitResult)ht;
        BlockLinkPort.of(WorldBlockPos.of((Level)player.m_284548_(), bht.m_82425_())).ifPresentOrElse(blp -> {
            blp.input(blp.in(index), value);
            BlockLinkPort.propagateCombinational(new BlockLinkPort.PropagateContext(), blp);
        }, () -> source.m_81352_((Component)Component.m_237113_((String)"BlockLinkPort Not Found")));
        return 1;
    }

    public static int outputCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        int index = (Integer)context.getArgument("portId", Integer.class);
        double value = (Double)context.getArgument("value", Double.class);
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set neglect a block!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        HitResult ht = player.m_19907_(5.0, 1.0f, false);
        if (!(ht instanceof BlockHitResult)) {
            source.m_81352_((Component)Component.m_237113_((String)"No block Found in your vicinity"));
            return 0;
        }
        BlockHitResult bht = (BlockHitResult)ht;
        BlockLinkPort.of(WorldBlockPos.of((Level)player.m_284548_(), bht.m_82425_())).ifPresentOrElse(blp -> {
            blp.__raw().updateOutput(index, value);
            BlockLinkPort.propagateCombinational(new BlockLinkPort.PropagateContext(), blp);
        }, () -> source.m_81352_((Component)Component.m_237113_((String)"BlockLinkPort Not Found")));
        return 1;
    }

    public static int saveCircuitCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        String saveName = (String)context.getArgument("saveName", String.class);
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set save a circuit!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        ItemStack stack = player.m_21120_(InteractionHand.MAIN_HAND);
        if (!stack.m_150930_((Item)ControlCraftItems.CIRCUIT_COMPILER.get())) {
            source.m_81352_((Component)Component.m_237113_((String)"No compiler found in your main hand"));
            return 0;
        }
        CircuitCompilerItem.save(saveName, stack);
        return 1;
    }

    public static int loadCircuitCommand(CommandContext<CommandSourceStack> context) {
        ItemStack stack;
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        String saveName = (String)context.getArgument("saveName", String.class);
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set save a circuit!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        ItemStack itemStack = stack = player.m_7500_() ? ControlCraftItems.CIRCUIT_COMPILER.asStack() : player.m_21120_(InteractionHand.MAIN_HAND);
        if (!stack.m_150930_((Item)ControlCraftItems.CIRCUIT_COMPILER.get())) {
            source.m_81352_((Component)Component.m_237113_((String)"No compiler found in your main hand"));
            return 0;
        }
        try {
            CircuitCompilerItem.load(player.m_7755_().getString(), saveName, stack);
            stack.m_41714_((Component)Component.m_237113_((String)saveName));
            if (player.m_7500_()) {
                player.m_36176_(stack, false);
            } else {
                player.m_21008_(InteractionHand.MAIN_HAND, stack);
            }
            source.m_288197_(() -> Component.m_237113_((String)("Circuit load successful with size: " + (double)stack.m_41784_().m_263179_() / 1000.0 + " KB")), false);
        }
        catch (IOException ioe) {
            source.m_81352_((Component)Component.m_237113_((String)"circuit is missing, please upload..."));
        }
        catch (Exception e) {
            source.m_81352_((Component)Component.m_237113_((String)("Failed to load circuit: " + e.getMessage())));
            ControlCraft.LOGGER.error("Failed to load circuit: " + e.getMessage(), (Throwable)e);
            return 0;
        }
        return 1;
    }

    public static int uploadCircuitCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        String saveName = (String)context.getArgument("saveName", String.class);
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set save a circuit!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        CodeUploadRequestPacket p = new CodeUploadRequestPacket(saveName, CodeUploadRequestPacket.Type.CIRCUIT);
        ControlCraftPackets.sendToPlayer(p, player);
        return 1;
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
        ItemStack stack;
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        String saveName = (String)context.getArgument("saveName", String.class);
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set save a circuit!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        ItemStack itemStack = stack = player.m_7500_() ? ControlCraftItems.LUA_COMPILER.asStack() : player.m_21120_(InteractionHand.MAIN_HAND);
        if (!stack.m_150930_((Item)ControlCraftItems.LUA_COMPILER.get())) {
            source.m_81352_((Component)Component.m_237113_((String)"No compiler found in your main hand"));
            return 0;
        }
        try {
            LuaCompilerItem.load(player.m_7755_().getString(), saveName, stack);
            stack.m_41714_((Component)Component.m_237113_((String)saveName));
            if (player.m_7500_()) {
                player.m_36176_(stack, false);
            } else {
                player.m_21008_(InteractionHand.MAIN_HAND, stack);
            }
            source.m_288197_(() -> Component.m_237113_((String)("Circuit load successful with size: " + (double)stack.m_41784_().m_263179_() / 1000.0 + " KB")), false);
        }
        catch (IOException ioe) {
            source.m_81352_((Component)Component.m_237113_((String)"lua is missing, please upload..."));
        }
        catch (Exception e) {
            source.m_81352_((Component)Component.m_237113_((String)("Failed to load lua: " + e.getMessage())));
            ControlCraft.LOGGER.error("Failed to load lua: " + e.getMessage(), (Throwable)e);
            return 0;
        }
        return 1;
    }

    public static int loadLookedComputerLuaCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        String saveName = (String)context.getArgument("saveName", String.class);
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to load lua into a computer!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        HitResult ht = player.m_19907_(8.0, 1.0f, false);
        if (!(ht instanceof BlockHitResult)) {
            source.m_81352_((Component)Component.m_237113_((String)"No block found in your sight."));
            return 0;
        }
        BlockHitResult bht = (BlockHitResult)ht;
        return BlockEntityGetter.getLevelBlockEntityAt((Level)player.m_284548_(), bht.m_82425_(), ComputerBlockEntity.class).map(computer -> {
            try {
                String code = LuaCompilerItem.loadCode(player.m_7755_().getString(), saveName);
                computer.loadCode(code);
                computer.m_6596_();
                source.m_288197_(() -> Component.m_237113_((String)("Loaded lua '" + saveName + "' into computer at " + bht.m_82425_().m_123344_())), false);
                return 1;
            }
            catch (IOException ioe) {
                source.m_81352_((Component)Component.m_237113_((String)("Lua not found: " + ioe.getMessage())));
                return 0;
            }
            catch (Exception e) {
                source.m_81352_((Component)Component.m_237113_((String)("Failed to load lua into computer: " + e.getMessage())));
                ControlCraft.LOGGER.error("Failed to load lua into looked computer: " + e.getMessage(), (Throwable)e);
                return 0;
            }
        }).orElseGet(() -> {
            source.m_81352_((Component)Component.m_237113_((String)"The block you are looking at is not a computer."));
            return 0;
        });
    }

    public static int uploadLuaCommand(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        String saveName = (String)context.getArgument("saveName", String.class);
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to set save a circuit!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        CodeUploadRequestPacket p = new CodeUploadRequestPacket(saveName, CodeUploadRequestPacket.Type.LUACUIT);
        ControlCraftPackets.sendToPlayer(p, player);
        return 1;
    }

    public static int stepCimulinkCommand(CommandContext<CommandSourceStack> context) {
        try {
            BlockLinkPort.preMainTick();
            BlockLinkPort.postMainTick();
        }
        catch (Exception e) {
            ((CommandSourceStack)context.getSource()).m_81352_((Component)Component.m_237113_((String)("An error occurred while stepping the Cimulink: " + e.getMessage())));
        }
        return 1;
    }

    public static int stepCombinationalCimulinkCommand(CommandContext<CommandSourceStack> context) {
        try {
            BlockLinkPort.preMainTick();
        }
        catch (Exception e) {
            ((CommandSourceStack)context.getSource()).m_81352_((Component)Component.m_237113_((String)("An error occurred while stepping the Combinational: " + e.getMessage())));
        }
        return 1;
    }

    public static int stepTemporalCimulinkCommand(CommandContext<CommandSourceStack> context) {
        try {
            BlockLinkPort.postMainTick();
        }
        catch (Exception e) {
            ((CommandSourceStack)context.getSource()).m_81352_((Component)Component.m_237113_((String)("An error occurred while stepping the Temporal: " + e.getMessage())));
        }
        return 1;
    }

    public static int toggleCimulinkDebugMode(CommandContext<CommandSourceStack> context) {
        BlockLinkPort.DEBUG_STEPPING_MODE = !BlockLinkPort.DEBUG_STEPPING_MODE;
        ((CommandSourceStack)context.getSource()).m_288197_(() -> Component.m_237113_((String)("Cimulink debug mode is now " + (BlockLinkPort.DEBUG_STEPPING_MODE ? "enabled" : "disabled"))), false);
        return 1;
    }

    public static int getGodLuaMode(CommandContext<CommandSourceStack> context) {
        ((CommandSourceStack)context.getSource()).m_288197_(() -> Component.m_237113_((String)("Cimulink god lua mode is currently " + (CimulinkLua.GOD_LUA_MODE ? "enabled" : "disabled"))), false);
        return 1;
    }

    public static int setGodLuaMode(CommandContext<CommandSourceStack> context) {
        boolean on;
        CimulinkLua.GOD_LUA_MODE = on = ((Boolean)context.getArgument("on", Boolean.class)).booleanValue();
        ((CommandSourceStack)context.getSource()).m_288197_(() -> Component.m_237113_((String)("Cimulink god lua mode is now " + (on ? "enabled" : "disabled") + ". Reload lua scripts to apply the change to newly created environments.")), true);
        return 1;
    }

    public static int debugLookedShipClusterCommand(CommandContext<CommandSourceStack> context) {
        AABB clipBox;
        Vec3 to;
        CommandSourceStack source = (CommandSourceStack)context.getSource();
        if (source.m_230896_() == null) {
            source.m_81352_((Component)Component.m_237113_((String)"You must be a player to inspect a ship cluster!"));
            return 0;
        }
        ServerPlayer player = source.m_230896_();
        Vec3 from = player.m_146892_();
        ShipHitResult hit = ClipUtils.clipShip(from, to = from.m_82549_(player.m_20252_(1.0f).m_82490_(256.0)), clipBox = new AABB(from, to).m_82400_(1.0), 0.1, (Level)player.m_284548_(), ship -> true);
        if (hit == null) {
            source.m_81352_((Component)Component.m_237113_((String)"No ship found in your sight."));
            return 0;
        }
        long shipId = hit.ship().getId();
        boolean cachedBeforeQuery = ConstraintClusterUtil.CLUSTER_CACHE.asMap().containsKey(shipId);
        Set<Long> cluster = ConstraintClusterUtil.cachedClusterOf(shipId);
        String clusterText = cluster.stream().sorted().map(String::valueOf).collect(Collectors.joining(", "));
        source.m_288197_(() -> Component.m_237113_((String)("Looked ship id=" + shipId + ", cachedBefore=" + cachedBeforeQuery + ", clusterSize=" + cluster.size())), false);
        source.m_288197_(() -> Component.m_237113_((String)("Cluster: [" + clusterText + "]")), false);
        return 1;
    }

    public static int enableCameraTrack(CommandContext<CommandSourceStack> context) {
        boolean on;
        BlockPropertyConfig._CAMERA_TRACK_CHUNKS = on = ((Boolean)context.getArgument("on", Boolean.class)).booleanValue();
        return 1;
    }

    public static void registerServerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.m_82127_((String)"controlcraft").then(ControlCraftServerCommands.lt("clear-attachment").executes(context -> {
            ControlCraftServerCommands.clearAllAttachments();
            return 1;
        }))).then(ControlCraftServerCommands.lt("free-key").then(ControlCraftServerCommands.arg("protocol", LongArgumentType.longArg()).then(ControlCraftServerCommands.arg("name", StringArgumentType.string()).executes(ControlCraftServerCommands::freeCommand))))).then(ControlCraftServerCommands.lt("debug-count-fake-player").executes(ControlCraftServerCommands::countFPCommand))).then(ControlCraftServerCommands.lt("save-all-constraints").executes(ControlCraftServerCommands::saveAllConstraintsCommand))).then(ControlCraftServerCommands.lt("cam-track-chunks").then(ControlCraftServerCommands.arg("on", BoolArgumentType.bool()).executes(ControlCraftServerCommands::enableCameraTrack))));
        dispatcher.register((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.m_82127_((String)"cimulink").then(ControlCraftServerCommands.lt("in").then(ControlCraftServerCommands.arg("portId", IntegerArgumentType.integer()).then(ControlCraftServerCommands.arg("value", DoubleArgumentType.doubleArg()).executes(ControlCraftServerCommands::inputCommand))))).then(ControlCraftServerCommands.lt("out").then(ControlCraftServerCommands.arg("portId", IntegerArgumentType.integer()).then(ControlCraftServerCommands.arg("value", DoubleArgumentType.doubleArg()).executes(ControlCraftServerCommands::outputCommand))))).then(ControlCraftServerCommands.lt("tick-at-physics-thread").then(ControlCraftServerCommands.arg("physics", BoolArgumentType.bool()).executes(ControlCraftServerCommands::circuitThreadCommand)))).then(ControlCraftServerCommands.lt("observe-circuit").executes(ControlCraftServerCommands::observeCircuitCommand))).then(ControlCraftServerCommands.lt("save-circuit").then(ControlCraftServerCommands.arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::saveCircuitCommand)))).then(ControlCraftServerCommands.lt("load-circuit").then(ControlCraftServerCommands.arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::loadCircuitCommand)))).then(ControlCraftServerCommands.lt("step").executes(ControlCraftServerCommands::stepCimulinkCommand))).then(ControlCraftServerCommands.lt("toggle-debug-mode").executes(ControlCraftServerCommands::toggleCimulinkDebugMode))).then(((LiteralArgumentBuilder)((LiteralArgumentBuilder)ControlCraftServerCommands.lt("god-lua-mode").requires(source -> source.m_6761_(2))).executes(ControlCraftServerCommands::getGodLuaMode)).then(ControlCraftServerCommands.arg("on", BoolArgumentType.bool()).executes(ControlCraftServerCommands::setGodLuaMode)))).then(((LiteralArgumentBuilder)ControlCraftServerCommands.lt("debug-looked-ship-cluster").requires(source -> source.m_6761_(2))).executes(ControlCraftServerCommands::debugLookedShipClusterCommand))).then(ControlCraftServerCommands.lt("load-lua").then(ControlCraftServerCommands.arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::loadLuaCommand)))).then(ControlCraftServerCommands.lt("upload-lua").then(ControlCraftServerCommands.arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::uploadLuaCommand)))).then(ControlCraftServerCommands.lt("load-computer-lua").then(ControlCraftServerCommands.arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::loadLookedComputerLuaCommand)))).then(ControlCraftServerCommands.lt("upload-circuit").then(ControlCraftServerCommands.arg("saveName", StringArgumentType.string()).executes(ControlCraftServerCommands::uploadCircuitCommand))));
        dispatcher.register((LiteralArgumentBuilder)Commands.m_82127_((String)"luaj").then(ControlCraftServerCommands.lt("test").executes(ControlCraftServerCommands::testLuaj)));
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        ControlCraftServerCommands.registerServerCommands((CommandDispatcher<CommandSourceStack>)event.getDispatcher());
    }
}

