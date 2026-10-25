/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.multiplayer.ClientLevel
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData$BlockEntityTagOutput
 *  net.minecraft.world.level.ChunkPos
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.chunk.ChunkAccess
 *  net.minecraft.world.level.chunk.LevelChunk
 *  net.minecraftforge.common.MinecraftForge
 *  net.minecraftforge.event.level.ChunkEvent$Load
 *  net.minecraftforge.event.level.ChunkEvent$Unload
 *  net.minecraftforge.eventbus.api.Event
 */
package com.verr1.controlcraft.foundation.camera;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.Event;

public class CameraClientChunkCacheExtension {
    private static final Long2ObjectOpenHashMap<LevelChunk> CHUNK_MAP = new Long2ObjectOpenHashMap();
    private static final Long2ObjectOpenHashMap<LevelChunk> CHUNK_MAP_OTHER_THREADS = new Long2ObjectOpenHashMap();

    private CameraClientChunkCacheExtension() {
    }

    public static void drop(ClientLevel level, ChunkPos chunkPos) {
        long chunkPosLong;
        LevelChunk chunk;
        if (Minecraft.m_91087_().m_18695_() && (chunk = (LevelChunk)CHUNK_MAP.get(chunkPosLong = chunkPos.m_45588_())) != null) {
            CameraClientChunkCacheExtension.modifyChunkMaps(map -> map.remove(chunkPosLong));
            MinecraftForge.EVENT_BUS.post((Event)new ChunkEvent.Unload((ChunkAccess)chunk));
            level.m_104665_(chunk);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static LevelChunk getChunk(int x, int z) {
        long chunkPos = ChunkPos.m_45589_((int)x, (int)z);
        if (Minecraft.m_91087_().m_18695_()) {
            return (LevelChunk)CHUNK_MAP.get(chunkPos);
        }
        Long2ObjectOpenHashMap<LevelChunk> long2ObjectOpenHashMap = CHUNK_MAP_OTHER_THREADS;
        synchronized (long2ObjectOpenHashMap) {
            return (LevelChunk)CHUNK_MAP_OTHER_THREADS.get(chunkPos);
        }
    }

    public static int size() {
        return CHUNK_MAP.size();
    }

    public static LevelChunk replaceWithPacketData(ClientLevel level, int x, int z, FriendlyByteBuf packetData, CompoundTag chunkTag, Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> tagOutput) {
        if (!Minecraft.m_91087_().m_18695_()) {
            throw new UnsupportedOperationException("replaceWithPacketData called off-thread, this shouldn't happen!");
        }
        ChunkPos chunkPos = new ChunkPos(x, z);
        long longChunkPos = chunkPos.m_45588_();
        LevelChunk chunk = (LevelChunk)CHUNK_MAP.get(longChunkPos);
        if (chunk == null) {
            LevelChunk newChunk;
            chunk = newChunk = new LevelChunk((Level)level, chunkPos);
            chunk.m_187971_(packetData, chunkTag, tagOutput);
            CameraClientChunkCacheExtension.modifyChunkMaps(map -> map.put(longChunkPos, (Object)newChunk));
        }
        level.m_171649_(chunkPos);
        MinecraftForge.EVENT_BUS.post((Event)new ChunkEvent.Load((ChunkAccess)chunk, false));
        return chunk;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private static void modifyChunkMaps(Consumer<Long2ObjectOpenHashMap<LevelChunk>> operation) {
        operation.accept(CHUNK_MAP);
        Long2ObjectOpenHashMap<LevelChunk> long2ObjectOpenHashMap = CHUNK_MAP_OTHER_THREADS;
        synchronized (long2ObjectOpenHashMap) {
            operation.accept(CHUNK_MAP_OTHER_THREADS);
        }
    }

    public static void clear() {
        CHUNK_MAP.clear();
        CHUNK_MAP_OTHER_THREADS.clear();
    }
}

