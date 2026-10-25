/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.ChatFormatting
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.LevelAccessor
 *  net.minecraftforge.event.TickEvent$LevelTickEvent
 *  net.minecraftforge.event.TickEvent$Phase
 *  net.minecraftforge.event.TickEvent$ServerTickEvent
 *  net.minecraftforge.event.entity.player.PlayerEvent$PlayerLoggedInEvent
 *  net.minecraftforge.event.level.LevelEvent$Load
 *  net.minecraftforge.event.level.LevelEvent$Unload
 *  net.minecraftforge.event.server.ServerStartedEvent
 *  net.minecraftforge.event.server.ServerStartingEvent
 *  net.minecraftforge.event.server.ServerStoppingEvent
 *  net.minecraftforge.eventbus.api.SubscribeEvent
 *  net.minecraftforge.fml.LogicalSide
 *  net.minecraftforge.fml.ModList
 *  net.minecraftforge.fml.common.Mod$EventBusSubscriber
 */
package com.verr1.controlcraft.events;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.cctweaked.delegation.ComputerCraftDelegation;
import com.verr1.controlcraft.content.compact.tweak.impl.TweakedLinkedControllerServerHandlerExtension;
import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkBus;
import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkPorts;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.SpeedControllerPlant;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.managers.ChunkManager;
import com.verr1.controlcraft.foundation.managers.ConstraintCenter;
import com.verr1.controlcraft.foundation.managers.SpatialLinkManager;
import com.verr1.controlcraft.foundation.type.descriptive.MiscDescription;
import com.verr1.controlcraft.registry.ControlCraftAttachments;
import com.verr1.controlcraft.utils.AsyncDebugFileLogger;
import com.verr1.controlcraft.utils.GlobalTickClock;
import com.verr1.controlcraft.utils.TimeCache;
import java.util.concurrent.Executors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber
public class ControlCraftEvents {
    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        BlockEntityGetter.create(event.getServer());
        ConstraintCenter.onServerStaring(event.getServer());
        ControlCraftServer.INSTANCE = event.getServer();
        ControlCraftServer.OVERWORLD = event.getServer().m_129783_();
        ControlCraftServer.LUA_THREAD = Executors.newSingleThreadExecutor();
        GlobalTickClock.reset();
        AsyncDebugFileLogger.start();
        ControlCraftAttachments.register();
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        BlockLinkPort.RUN_AT_PHYSICS_THREAD = BlockPropertyConfig._PHYSICS_THREAD_CIMULINK;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            GlobalTickClock.tickGame();
            ControlCraftServer.SERVER_EXECUTOR.tick();
            SpatialLinkManager.tick();
            ChunkManager.tick();
            ControlCraftServer.CC_NETWORK.tick();
            BlockLinkPort.preMainTick();
            SpeedControllerPlant.ASYNC_SCHEDULER.tick();
            CimulinkBus.tickAll();
            CimulinkPorts.tick();
            TimeCache.tick();
            ConstraintCenter.tick();
        } else if (event.phase == TickEvent.Phase.END) {
            BlockLinkPort.postMainTick();
        }
    }

    @SubscribeEvent
    public static void onServerWorldTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.START && event.side != LogicalSide.CLIENT) {
            Level world = event.level;
            TweakedLinkedControllerServerHandlerExtension.tick((LevelAccessor)world);
        }
    }

    @SubscribeEvent
    public static void onLoadWorld(LevelEvent.Load event) {
        LevelAccessor world = event.getLevel();
        ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.onLoadWorld(world);
    }

    @SubscribeEvent
    public static void onUnloadWorld(LevelEvent.Unload event) {
        LevelAccessor world = event.getLevel();
        ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.onUnloadWorld(world);
    }

    @SubscribeEvent
    public static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ModList.get().isLoaded("patchouli")) {
            event.getEntity().m_213846_((Component)Component.m_237113_((String)"[Control Craft]").m_130938_(s -> s.m_131140_(ChatFormatting.GOLD).m_131136_(Boolean.valueOf(true)).m_131162_(Boolean.valueOf(true))).m_7220_((Component)MiscDescription.SUGGEST_PATCHOULI.specific().stream().reduce(Component.m_237119_(), (a, b) -> a.m_6881_().m_7220_((Component)Component.m_237113_((String)" ")).m_7220_(b).m_130938_(s -> s.m_131136_(Boolean.valueOf(false)).m_131140_(ChatFormatting.AQUA)))));
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ConstraintCenter.onServerStopping(event.getServer());
        BlockLinkPort.onClose();
        AsyncDebugFileLogger.stop();
        GlobalTickClock.reset();
    }

    public static void onPhysicsTickStart() {
        GlobalTickClock.tickPhys();
        ComputerCraftDelegation.lockDelegateThread();
        BlockLinkPort.prePhysicsTick();
    }

    public static void onPhysicsTickEnd() {
        ComputerCraftDelegation.freeDelegateThread();
    }
}

