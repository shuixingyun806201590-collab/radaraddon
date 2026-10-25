/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.collect.ImmutableList$Builder
 *  it.unimi.dsi.fastutil.ints.Int2ObjectMap
 *  javax.annotation.Nullable
 *  kotlin.Pair
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Position
 *  net.minecraft.core.SectionPos
 *  net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket
 *  net.minecraft.server.level.ChunkHolder
 *  net.minecraft.server.level.ChunkMap
 *  net.minecraft.server.level.ChunkMap$DistanceManager
 *  net.minecraft.server.level.ChunkMap$TrackedEntity
 *  net.minecraft.server.level.PlayerMap
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.level.ChunkPos
 *  net.minecraft.world.level.chunk.LevelChunk
 *  net.minecraft.world.phys.Vec3
 *  org.apache.commons.lang3.mutable.MutableObject
 *  org.joml.Vector3dc
 *  org.spongepowered.asm.mixin.Final
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Shadow
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.At$Shift
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable
 *  org.spongepowered.asm.mixin.injection.callback.LocalCapture
 */
package com.verr1.controlcraft.mixin.camera;

import com.google.common.collect.ImmutableList;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.managers.ServerCameraManager;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IServerPlayerDuck;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.PlayerMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.mutable.MutableObject;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(value={ChunkMap.class})
public abstract class MixinChunkMap {
    @Shadow
    int f_140126_;
    @Shadow
    @Final
    private Int2ObjectMap<ChunkMap.TrackedEntity> f_140150_;
    @Shadow
    @Final
    private PlayerMap f_140149_;
    @Shadow
    @Final
    private ChunkMap.DistanceManager f_140145_;

    @Shadow
    protected abstract void m_183754_(ServerPlayer var1, ChunkPos var2, MutableObject<ClientboundLevelChunkWithLightPacket> var3, boolean var4, boolean var5);

    @Shadow
    protected abstract boolean m_140329_(ServerPlayer var1);

    @Shadow
    @Nullable
    protected abstract ChunkHolder m_140327_(long var1);

    @Inject(method={"updateChunkTracking"}, at={@At(value="HEAD")})
    private void onUpdateChunkTracking(ServerPlayer p_183755_, ChunkPos p_183756_, MutableObject<ClientboundLevelChunkWithLightPacket> p_183757_, boolean p_183758_, boolean p_183759_, CallbackInfo ci) {
        ChunkHolder chunkholder;
        if (!p_183759_ || p_183758_ || (chunkholder = this.m_140327_(p_183756_.m_45588_())) == null || chunkholder.m_140085_() == null) {
            // empty if block
        }
    }

    @Inject(method={"move(Lnet/minecraft/server/level/ServerPlayer;)V"}, at={@At(value="INVOKE", target="Lnet/minecraft/core/SectionPos;x()I", shift=At.Shift.BEFORE)}, cancellable=true)
    private void moveCamera(ServerPlayer player, CallbackInfo ci) {
        if (!BlockPropertyConfig._CAMERA_TRACK_CHUNKS) {
            return;
        }
        if (!ServerCameraManager.isRegistered(player.m_20148_())) {
            return;
        }
        if (!BlockPropertyConfig._CAMERA_TRACK_CHUNKS || !ServerCameraManager.isRegistered(player.m_20148_())) {
            return;
        }
        CameraBlockEntity cam = Optional.ofNullable(ServerCameraManager.getCamera(player)).flatMap(p -> BlockEntityGetter.INSTANCE.getBlockEntityAt(p.globalPos(), CameraBlockEntity.class)).orElse(null);
        if (cam == null) {
            return;
        }
        ci.cancel();
        Vec3 camPos = ValkyrienSkies.toMinecraft((Vector3dc)cam.getCameraPosition());
        SectionPos thisSectionPos = SectionPos.m_235863_((Position)camPos);
        SectionPos lastSectionPos = cam.tracker.lastSectionPos();
        cam.tracker.setLastSectionPos(thisSectionPos);
        SectionPos copy = Optional.of(player).filter(IServerPlayerDuck.class::isInstance).map(IServerPlayerDuck.class::cast).map(s -> s.controlcraft$getAndSetLastSectionPos(SectionPos.m_123199_((BlockPos)player.m_20183_()))).orElse(player.m_8965_());
        int p_nx = SectionPos.m_123171_((int)player.m_146903_());
        int p_nz = SectionPos.m_123171_((int)player.m_146907_());
        int p_ox = copy.m_123341_();
        int p_oz = copy.m_123343_();
        int c_nx = thisSectionPos.m_123341_();
        int c_nz = thisSectionPos.m_123343_();
        int c_ox = lastSectionPos.m_123170_();
        int c_oz = lastSectionPos.m_123222_();
        if (thisSectionPos.equals((Object)lastSectionPos) && p_nx == p_ox && p_nz == p_oz) {
            return;
        }
        HashSet<Pair<Integer, Integer>> toUnloadSet = new HashSet<Pair<Integer, Integer>>();
        HashSet<Pair<Integer, Integer>> toLoadSet = new HashSet<Pair<Integer, Integer>>();
        HashSet<Pair<Integer, Integer>> toMaintain = new HashSet<Pair<Integer, Integer>>();
        MixinChunkMap.util(toUnloadSet, toLoadSet, toMaintain, c_nx, c_nz, c_ox, c_oz, this.f_140126_ + 1);
        MixinChunkMap.util(toUnloadSet, toLoadSet, toMaintain, p_nx, p_nz, p_ox, p_oz, this.f_140126_ + 1);
        List<Pair> unload = toUnloadSet.stream().filter(t -> !toMaintain.contains(t)).toList();
        List<Pair> load = toLoadSet.stream().filter(t -> !toMaintain.contains(t)).toList();
        unload.forEach(xz -> this.m_183754_(player, new ChunkPos(((Integer)xz.getFirst()).intValue(), ((Integer)xz.getSecond()).intValue()), (MutableObject<ClientboundLevelChunkWithLightPacket>)new MutableObject(), true, false));
        load.forEach(xz -> this.m_183754_(player, new ChunkPos(((Integer)xz.getFirst()).intValue(), ((Integer)xz.getSecond()).intValue()), (MutableObject<ClientboundLevelChunkWithLightPacket>)new MutableObject(), false, true));
    }

    @Inject(method={"playerLoadedChunk"}, at={@At(value="HEAD")})
    private void controlcraft$onPlayerLoadChunk(ServerPlayer p_183761_, MutableObject<ClientboundLevelChunkWithLightPacket> p_183762_, LevelChunk chunkPos, CallbackInfo ci) {
    }

    @Inject(method={"getPlayers"}, at={@At(value="INVOKE", target="Lnet/minecraft/server/level/ServerPlayer;getLastSectionPos()Lnet/minecraft/core/SectionPos;")}, locals=LocalCapture.CAPTURE_FAILSOFT)
    private void controlcraft$sendChunksToCameras(ChunkPos pos, boolean boundaryOnly, CallbackInfoReturnable<List<ServerPlayer>> cir, Set<ServerPlayer> $, ImmutableList.Builder<ServerPlayer> playerList, Iterator<Player> $$, ServerPlayer player) {
        SectionPos playerPos = player.m_8965_();
        if (!ChunkMap.m_200878_((int)pos.f_45578_, (int)pos.f_45579_, (int)playerPos.m_123170_(), (int)playerPos.m_123222_(), (int)this.f_140126_)) {
            SectionPos camPos = ServerCameraManager.getCameraOrPlayerSection(player);
            if (!ChunkMap.m_200878_((int)pos.f_45578_, (int)pos.f_45579_, (int)camPos.m_123170_(), (int)camPos.m_123222_(), (int)this.f_140126_)) {
                return;
            }
            playerList.add((Object)player);
        }
    }

    private static void util(Set<Pair<Integer, Integer>> toUnloadSet, Set<Pair<Integer, Integer>> toLoadSet, Set<Pair<Integer, Integer>> toMaintain, int nx, int nz, int ox, int oz, int viewDistance) {
        if (Math.abs(ox - nx) <= viewDistance * 2 && Math.abs(oz - nz) <= viewDistance * 2) {
            int xMin = Math.min(nx, ox) - viewDistance;
            int zMin = Math.min(nz, oz) - viewDistance;
            int xMax = Math.max(nx, ox) + viewDistance;
            int zMax = Math.max(nz, oz) + viewDistance;
            for (int x = xMin; x <= xMax; ++x) {
                for (int z = zMin; z <= zMax; ++z) {
                    boolean loaded = ChunkMap.m_200878_((int)x, (int)z, (int)ox, (int)oz, (int)(viewDistance - 1));
                    boolean toLoad = ChunkMap.m_200878_((int)x, (int)z, (int)nx, (int)nz, (int)(viewDistance - 1));
                    if (loaded && !toLoad) {
                        toUnloadSet.add((Pair<Integer, Integer>)new Pair((Object)x, (Object)z));
                    }
                    if (!loaded && toLoad) {
                        toLoadSet.add((Pair<Integer, Integer>)new Pair((Object)x, (Object)z));
                    }
                    if (!loaded || !toLoad) continue;
                    toMaintain.add((Pair<Integer, Integer>)new Pair((Object)x, (Object)z));
                }
            }
        } else {
            int z;
            int x;
            for (x = ox - viewDistance; x <= ox + viewDistance; ++x) {
                for (z = oz - viewDistance; z <= oz + viewDistance; ++z) {
                    if (!ChunkMap.m_200878_((int)x, (int)z, (int)ox, (int)oz, (int)(viewDistance - 1))) continue;
                    toUnloadSet.add((Pair<Integer, Integer>)new Pair((Object)x, (Object)z));
                }
            }
            for (x = nx - viewDistance; x <= nx + viewDistance; ++x) {
                for (z = nz - viewDistance; z <= nz + viewDistance; ++z) {
                    if (!ChunkMap.m_200878_((int)x, (int)z, (int)nx, (int)nz, (int)(viewDistance - 1))) continue;
                    toLoadSet.add((Pair<Integer, Integer>)new Pair((Object)x, (Object)z));
                }
            }
        }
    }
}

