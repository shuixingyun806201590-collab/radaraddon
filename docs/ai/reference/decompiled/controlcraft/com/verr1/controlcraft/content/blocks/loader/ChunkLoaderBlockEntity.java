/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.ChunkPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.Ship
 */
package com.verr1.controlcraft.content.blocks.loader;

import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.loader.WorldChunkPos;
import com.verr1.controlcraft.foundation.managers.ChunkManager;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;

public class ChunkLoaderBlockEntity
extends OnShipBlockEntity {
    public static final ConcurrentHashMap<WorldChunkPos, Integer> commonLevelChunkHolders = new ConcurrentHashMap();
    private static final ConcurrentHashMap<Long, Integer> selfChunkDisclaimTicks = new ConcurrentHashMap();
    private int radius = BlockPropertyConfig._CHUNK_LOADER_RADIUS;

    public ChunkLoaderBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public void tickClaimNew() {
        Ship ship = this.getShipOn();
        if (ship == null) {
            return;
        }
        Vector3dc shipWorldPosition = ship.getTransform().getPositionInWorld();
        BlockPos chunkBlockPos = new BlockPos((int)shipWorldPosition.x(), (int)shipWorldPosition.y(), (int)shipWorldPosition.z());
        for (int i = -this.radius; i <= this.radius; ++i) {
            for (int j = -this.radius; j <= this.radius; ++j) {
                ChunkPos resetChunkPos = new ChunkPos(chunkBlockPos.m_7918_(i * 16, 0, j * 16));
                this.claimChunk(resetChunkPos);
            }
        }
    }

    @Override
    public void tickServer() {
        this.tickClaimedChunks();
        this.tickClaimNew();
    }

    public void disclaimedAllChunks() {
        selfChunkDisclaimTicks.forEach((chunkPosLong, ticks) -> ChunkManager.disclaimChunk(this.m_58899_(), new WorldChunkPos(this.getDimensionID(), (long)chunkPosLong)));
    }

    public void tickClaimedChunks() {
        selfChunkDisclaimTicks.forEach((chunkPosLong, ticks) -> selfChunkDisclaimTicks.put((Long)chunkPosLong, ticks - 1));
        selfChunkDisclaimTicks.entrySet().stream().filter(entry -> (Integer)entry.getValue() <= 0).forEach(entry -> ChunkManager.disclaimChunk(this.m_58899_(), new WorldChunkPos(this.getDimensionID(), (Long)entry.getKey())));
        selfChunkDisclaimTicks.entrySet().removeIf(entry -> (Integer)entry.getValue() <= 0);
    }

    public void claimChunk(ChunkPos chunkPos) {
        ChunkManager.claimChunk(this.m_58899_(), new WorldChunkPos(this.getDimensionID(), chunkPos.m_45588_()));
        selfChunkDisclaimTicks.put(chunkPos.m_45588_(), 25);
    }

    @Override
    public void remove() {
        this.disclaimedAllChunks();
        super.destroy();
    }
}

