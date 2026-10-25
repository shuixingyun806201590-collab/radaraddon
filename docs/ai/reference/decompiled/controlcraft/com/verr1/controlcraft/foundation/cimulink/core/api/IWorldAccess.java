/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Position
 *  net.minecraft.core.registries.BuiltInRegistries
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.protocol.Packet
 *  net.minecraft.network.protocol.game.ClientboundSoundPacket
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.sounds.SoundEvent
 *  net.minecraft.sounds.SoundEvents
 *  net.minecraft.sounds.SoundSource
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.AABB
 *  net.minecraft.world.phys.Vec3
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 */
package com.verr1.controlcraft.foundation.cimulink.core.api;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.AsyncDebugFileLogger;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;

public interface IWorldAccess {
    public static final IWorldAccess EMPTY = new IWorldAccess(){

        @Override
        public void yell(float distance, String msg) {
        }

        @Override
        public void log(String msg) {
        }

        @Override
        public boolean debugLog(String fileName, String msg) {
            return false;
        }

        @Override
        public boolean resetDebugLog(String fileName) {
            return false;
        }

        @Override
        public String defaultDebugLogFile() {
            return "debug.log";
        }

        @Override
        public void beep(float distance, float volume, float pitch) {
        }
    };

    public void yell(float var1, String var2);

    public void log(String var1);

    public boolean debugLog(String var1, String var2);

    public boolean resetDebugLog(String var1);

    public String defaultDebugLogFile();

    public void beep(float var1, float var2, float var3);

    @Nullable
    default public LoadedServerShip loadedServerShip() {
        return null;
    }

    default public double[] debug_lastTickFlapControls() {
        return new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 0.0};
    }

    public static IWorldAccess of(final OnShipBlockEntity be) {
        final String defaultDebugLogFile = IWorldAccess.defaultDebugLogFileOf(be);
        return new IWorldAccess(){

            @Override
            public void yell(float distance, String msg) {
                Runnable task = () -> {
                    Level level = be.m_58904_();
                    Vec3 pos = ValkyrienSkies.toMinecraft((Vector3dc)be.position());
                    if (level != null && !level.f_46443_) {
                        List players = level.m_45976_(ServerPlayer.class, new AABB(BlockPos.m_274446_((Position)pos)).m_82400_((double)distance));
                        for (ServerPlayer player : players) {
                            player.m_213846_((Component)Component.m_237113_((String)msg));
                        }
                    }
                };
                ControlCraftServer.SERVER_EXECUTOR.executeLater(task, 1);
            }

            @Override
            public void log(String msg) {
                ControlCraft.LOGGER.info(msg);
            }

            @Override
            public boolean debugLog(String fileName, String msg) {
                return AsyncDebugFileLogger.appendLine(fileName, msg);
            }

            @Override
            public boolean resetDebugLog(String fileName) {
                return AsyncDebugFileLogger.resetFile(fileName);
            }

            @Override
            public String defaultDebugLogFile() {
                return defaultDebugLogFile;
            }

            @Override
            public void beep(float distance, float volume, float pitch) {
                Runnable task = () -> {
                    Level level = be.m_58904_();
                    Vec3 pos = ValkyrienSkies.toMinecraft((Vector3dc)be.position());
                    if (level != null && !level.f_46443_) {
                        List players = level.m_45976_(ServerPlayer.class, new AABB(BlockPos.m_274446_((Position)pos)).m_82400_((double)distance));
                        for (ServerPlayer player : players) {
                            player.f_8906_.m_9829_((Packet)new ClientboundSoundPacket(BuiltInRegistries.f_256894_.m_263177_((Object)((SoundEvent)SoundEvents.f_12216_.get())), SoundSource.BLOCKS, pos.f_82479_, pos.f_82480_, pos.f_82481_, volume, pitch, ThreadLocalRandom.current().nextLong()));
                        }
                    }
                };
                ControlCraftServer.SERVER_EXECUTOR.executeLater(task, 1);
            }

            @Override
            public double[] debug_lastTickFlapControls() {
                Vector3dc[] c = be.debug_lastTickFlapControls();
                if (c == null) {
                    return IWorldAccess.super.debug_lastTickFlapControls();
                }
                return new double[]{c[0].x(), c[0].y(), c[0].z(), c[1].x(), c[1].y(), c[1].z()};
            }

            @Override
            @Nullable
            public LoadedServerShip loadedServerShip() {
                return be.getLoadedServerShip();
            }
        };
    }

    public static IWorldAccess ofImmediate(final OnShipBlockEntity be) {
        final String defaultDebugLogFile = IWorldAccess.defaultDebugLogFileOf(be);
        return new IWorldAccess(){

            @Override
            public void yell(float distance, String msg) {
                Runnable task = () -> {
                    Level level = be.m_58904_();
                    Vec3 pos = ValkyrienSkies.toMinecraft((Vector3dc)be.position());
                    if (level != null && !level.f_46443_) {
                        List players = level.m_45976_(ServerPlayer.class, new AABB(BlockPos.m_274446_((Position)pos)).m_82400_((double)distance));
                        for (ServerPlayer player : players) {
                            player.m_213846_((Component)Component.m_237113_((String)msg));
                        }
                    }
                };
                task.run();
            }

            @Override
            public void log(String msg) {
                ControlCraft.LOGGER.info(msg);
            }

            @Override
            public boolean debugLog(String fileName, String msg) {
                return AsyncDebugFileLogger.appendLine(fileName, msg);
            }

            @Override
            public boolean resetDebugLog(String fileName) {
                return AsyncDebugFileLogger.resetFile(fileName);
            }

            @Override
            public String defaultDebugLogFile() {
                return defaultDebugLogFile;
            }

            @Override
            public void beep(float distance, float volume, float pitch) {
                Runnable task = () -> {
                    Level level = be.m_58904_();
                    Vec3 pos = ValkyrienSkies.toMinecraft((Vector3dc)be.position());
                    if (level != null && !level.f_46443_) {
                        List players = level.m_45976_(ServerPlayer.class, new AABB(BlockPos.m_274446_((Position)pos)).m_82400_((double)distance));
                        for (ServerPlayer player : players) {
                            player.f_8906_.m_9829_((Packet)new ClientboundSoundPacket(BuiltInRegistries.f_256894_.m_263177_((Object)((SoundEvent)SoundEvents.f_12216_.get())), SoundSource.BLOCKS, pos.f_82479_, pos.f_82480_, pos.f_82481_, volume, pitch, ThreadLocalRandom.current().nextLong()));
                        }
                    }
                };
                task.run();
            }

            @Override
            @Nullable
            public LoadedServerShip loadedServerShip() {
                return be.getLoadedServerShip();
            }
        };
    }

    public static String defaultDebugLogFileOf(OnShipBlockEntity be) {
        String dimension = Optional.ofNullable(be.m_58904_()).map(level -> be.getDimensionID()).orElse("unknown_dimension");
        BlockPos pos = be.m_58899_();
        String suggested = String.format("%s_%s_%d_%d_%d.log", be.getClass().getSimpleName(), dimension, pos.m_123341_(), pos.m_123342_(), pos.m_123343_());
        return AsyncDebugFileLogger.normalizeFileName(suggested);
    }
}

