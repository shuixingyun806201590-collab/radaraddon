/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.server.MinecraftServer
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraftforge.server.ServerLifecycleHooks
 *  org.apache.logging.log4j.Level
 *  org.apache.logging.log4j.core.config.Configurator
 */
package com.verr1.controlcraft;

import com.verr1.controlcraft.foundation.executor.Executor;
import com.verr1.controlcraft.foundation.managers.PeripheralNetwork;
import com.verr1.controlcraft.foundation.redstone.RedstoneLinkNetworkHandlerExtension;
import java.util.concurrent.ExecutorService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.config.Configurator;

public class ControlCraftServer {
    public static MinecraftServer INSTANCE;
    public static ServerLevel OVERWORLD;
    public static RedstoneLinkNetworkHandlerExtension DECIMAL_LINK_NETWORK_HANDLER;
    public static PeripheralNetwork CC_NETWORK;
    public static final Executor SERVER_EXECUTOR;
    public static ExecutorService LUA_THREAD;

    public static void ServerInit() {
        Configurator.setLevel((String)"org.valkyrienskies.core.impl.networking", (Level)Level.ERROR);
        Configurator.setLevel((String)"org.valkyrienskies.core.networking", (Level)Level.ERROR);
        Configurator.setLevel((String)"org.valkyrienskies.physics.networking", (Level)Level.ERROR);
    }

    public static boolean onMainThread() {
        if (INSTANCE == null) {
            return false;
        }
        return Thread.currentThread() == INSTANCE.m_6304_();
    }

    public static java.util.concurrent.Executor getMainThreadExecutor() {
        return task -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) {
                throw new IllegalStateException("MinecraftServer is not available. Ensure this is called after server initialization.");
            }
            server.execute(task);
        };
    }

    static {
        DECIMAL_LINK_NETWORK_HANDLER = new RedstoneLinkNetworkHandlerExtension();
        CC_NETWORK = new PeripheralNetwork();
        SERVER_EXECUTOR = new Executor();
    }
}

