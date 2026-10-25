/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.cache.CacheBuilder
 *  com.google.common.cache.CacheLoader
 *  com.google.common.cache.LoadingCache
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.GlobalPos
 *  net.minecraft.server.MinecraftServer
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.foundation;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class BlockEntityGetter {
    public static BlockEntityGetter INSTANCE = null;
    private final MinecraftServer server;
    private final LoadingCache<GlobalPos, Optional<BlockEntity>> cache = CacheBuilder.newBuilder().maximumSize(100L).expireAfterWrite(1L, TimeUnit.SECONDS).build((CacheLoader)new CacheLoader<GlobalPos, Optional<BlockEntity>>(){

        @NotNull
        public Optional<BlockEntity> load(@NotNull GlobalPos pos) {
            return Optional.ofNullable(BlockEntityGetter.this.server.m_129880_(pos.m_122640_())).map(level -> level.getExistingBlockEntity(pos.m_122646_()));
        }
    });

    public static BlockEntityGetter get() {
        return INSTANCE;
    }

    private BlockEntityGetter(MinecraftServer server) {
        this.server = server;
    }

    public static void create(MinecraftServer server) {
        INSTANCE = new BlockEntityGetter(server);
    }

    public <T> Optional<T> getBlockEntityAt(WorldBlockPos worldBlockPos, Class<T> clazz) {
        return this.getBlockEntityAt(worldBlockPos.globalPos(), clazz);
    }

    public <T> Optional<T> getBlockEntityAt(GlobalPos globalPos, Class<T> clazz) {
        return Optional.ofNullable(this.server.m_129880_(globalPos.m_122640_())).map(world -> world.getExistingBlockEntity(globalPos.m_122646_())).filter(clazz::isInstance).map(clazz::cast);
    }

    public <T> Optional<T> getExistingEntityAt(GlobalPos globalPos, Class<T> clazz) {
        return Optional.ofNullable(this.server.m_129880_(globalPos.m_122640_())).map(world -> world.getExistingBlockEntity(globalPos.m_122646_())).filter(clazz::isInstance).map(clazz::cast);
    }

    public <T> Optional<T> getExistingBlockEntityAt(WorldBlockPos worldBlockPos, Class<T> clazz) {
        return this.getExistingEntityAt(worldBlockPos.globalPos(), clazz);
    }

    public <T> Optional<T> getCachedBlockEntityAt(GlobalPos globalPos, Class<T> clazz) {
        try {
            return ((Optional)this.cache.get((Object)globalPos)).filter(clazz::isInstance).map(clazz::cast);
        }
        catch (ExecutionException e) {
            return Optional.empty();
        }
    }

    public boolean isLoaded(WorldBlockPos wbp) {
        return this.of(wbp).map(s -> s.m_46749_(wbp.pos())).orElse(false);
    }

    public static List<ServerPlayer> playerAround(WorldBlockPos wbp, double radius) {
        return Optional.ofNullable(wbp.level(ControlCraftServer.INSTANCE)).map(s -> s.m_8795_(p -> p.m_20182_().m_82554_(wbp.pos().m_252807_()) < radius)).orElse(List.of());
    }

    public Optional<ServerLevel> of(WorldBlockPos wbp) {
        return Optional.ofNullable(this.server.m_129880_(wbp.globalPos().m_122640_()));
    }

    public static <T> Optional<T> getLevelBlockEntityAt(@Nullable Level world, @NotNull BlockPos pos, Class<T> clazz) {
        return Optional.ofNullable(world).map(w -> w.getExistingBlockEntity(pos)).filter(clazz::isInstance).map(clazz::cast);
    }
}

