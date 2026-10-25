package com.verr1.controlcraft.mixin.camera;

import com.google.common.collect.ImmutableList.Builder;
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
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.PlayerMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ChunkMap.DistanceManager;
import net.minecraft.server.level.ChunkMap.TrackedEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin({ChunkMap.class})
public abstract class MixinChunkMap {
   @Shadow
   int f_140126_;
   @Shadow
   @Final
   private Int2ObjectMap<TrackedEntity> f_140150_;
   @Shadow
   @Final
   private PlayerMap f_140149_;
   @Shadow
   @Final
   private DistanceManager f_140145_;

   @Shadow
   protected abstract void m_183754_(ServerPlayer var1, ChunkPos var2, MutableObject<ClientboundLevelChunkWithLightPacket> var3, boolean var4, boolean var5);

   @Shadow
   protected abstract boolean m_140329_(ServerPlayer var1);

   @Shadow
   @Nullable
   protected abstract ChunkHolder m_140327_(long var1);

   @Inject(
      method = {"updateChunkTracking"},
      at = {@At("HEAD")}
   )
   private void onUpdateChunkTracking(
      ServerPlayer p_183755_,
      ChunkPos p_183756_,
      MutableObject<ClientboundLevelChunkWithLightPacket> p_183757_,
      boolean p_183758_,
      boolean p_183759_,
      CallbackInfo ci
   ) {
      if (p_183759_ && !p_183758_) {
         ChunkHolder chunkholder = this.m_140327_(p_183756_.m_45588_());
         if (chunkholder != null && chunkholder.m_140085_() == null) {
         }
      }
   }

   @Inject(
      method = {"move(Lnet/minecraft/server/level/ServerPlayer;)V"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/core/SectionPos;x()I",
         shift = Shift.BEFORE
      )},
      cancellable = true
   )
   private void moveCamera(ServerPlayer player, CallbackInfo ci) {
      if (BlockPropertyConfig._CAMERA_TRACK_CHUNKS && ServerCameraManager.isRegistered(player.m_20148_())) {
         CameraBlockEntity cam = Optional.ofNullable(ServerCameraManager.getCamera(player))
            .flatMap(p -> BlockEntityGetter.INSTANCE.getBlockEntityAt(p.globalPos(), CameraBlockEntity.class))
            .orElse(null);
         if (cam != null) {
            ci.cancel();
            Vec3 camPos = ValkyrienSkies.toMinecraft(cam.getCameraPosition());
            SectionPos thisSectionPos = SectionPos.m_235863_(camPos);
            SectionPos lastSectionPos = cam.tracker.lastSectionPos();
            cam.tracker.setLastSectionPos(thisSectionPos);
            SectionPos copy = Optional.of(player)
               .filter(IServerPlayerDuck.class::isInstance)
               .map(IServerPlayerDuck.class::cast)
               .map(s -> s.controlcraft$getAndSetLastSectionPos(SectionPos.m_123199_(player.m_20183_())))
               .orElse(player.m_8965_());
            int p_nx = SectionPos.m_123171_(player.m_146903_());
            int p_nz = SectionPos.m_123171_(player.m_146907_());
            int p_ox = copy.m_123341_();
            int p_oz = copy.m_123343_();
            int c_nx = thisSectionPos.m_123341_();
            int c_nz = thisSectionPos.m_123343_();
            int c_ox = lastSectionPos.m_123170_();
            int c_oz = lastSectionPos.m_123222_();
            if (!thisSectionPos.equals(lastSectionPos) || p_nx != p_ox || p_nz != p_oz) {
               Set<Pair<Integer, Integer>> toUnloadSet = new HashSet<>();
               Set<Pair<Integer, Integer>> toLoadSet = new HashSet<>();
               Set<Pair<Integer, Integer>> toMaintain = new HashSet<>();
               util(toUnloadSet, toLoadSet, toMaintain, c_nx, c_nz, c_ox, c_oz, this.f_140126_ + 1);
               util(toUnloadSet, toLoadSet, toMaintain, p_nx, p_nz, p_ox, p_oz, this.f_140126_ + 1);
               List<Pair<Integer, Integer>> unload = toUnloadSet.stream().filter(t -> !toMaintain.contains(t)).toList();
               List<Pair<Integer, Integer>> load = toLoadSet.stream().filter(t -> !toMaintain.contains(t)).toList();
               unload.forEach(xz -> this.m_183754_(player, new ChunkPos((Integer)xz.getFirst(), (Integer)xz.getSecond()), new MutableObject(), true, false));
               load.forEach(xz -> this.m_183754_(player, new ChunkPos((Integer)xz.getFirst(), (Integer)xz.getSecond()), new MutableObject(), false, true));
            }
         }
      }
   }

   @Inject(
      method = {"playerLoadedChunk"},
      at = {@At("HEAD")}
   )
   private void controlcraft$onPlayerLoadChunk(
      ServerPlayer p_183761_, MutableObject<ClientboundLevelChunkWithLightPacket> p_183762_, LevelChunk chunkPos, CallbackInfo ci
   ) {
   }

   @Inject(
      method = {"getPlayers"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/server/level/ServerPlayer;getLastSectionPos()Lnet/minecraft/core/SectionPos;"
      )},
      locals = LocalCapture.CAPTURE_FAILSOFT
   )
   private void controlcraft$sendChunksToCameras(
      ChunkPos pos,
      boolean boundaryOnly,
      CallbackInfoReturnable<List<ServerPlayer>> cir,
      Set<ServerPlayer> $,
      Builder<ServerPlayer> playerList,
      Iterator<Player> $$,
      ServerPlayer player
   ) {
      SectionPos playerPos = player.m_8965_();
      if (!ChunkMap.m_200878_(pos.f_45578_, pos.f_45579_, playerPos.m_123170_(), playerPos.m_123222_(), this.f_140126_)) {
         SectionPos camPos = ServerCameraManager.getCameraOrPlayerSection(player);
         if (!ChunkMap.m_200878_(pos.f_45578_, pos.f_45579_, camPos.m_123170_(), camPos.m_123222_(), this.f_140126_)) {
            return;
         }

         playerList.add(player);
      }
   }

   private static void util(
      Set<Pair<Integer, Integer>> toUnloadSet,
      Set<Pair<Integer, Integer>> toLoadSet,
      Set<Pair<Integer, Integer>> toMaintain,
      int nx,
      int nz,
      int ox,
      int oz,
      int viewDistance
   ) {
      if (Math.abs(ox - nx) <= viewDistance * 2 && Math.abs(oz - nz) <= viewDistance * 2) {
         int xMin = Math.min(nx, ox) - viewDistance;
         int zMin = Math.min(nz, oz) - viewDistance;
         int xMax = Math.max(nx, ox) + viewDistance;
         int zMax = Math.max(nz, oz) + viewDistance;

         for (int x = xMin; x <= xMax; x++) {
            for (int z = zMin; z <= zMax; z++) {
               boolean loaded = ChunkMap.m_200878_(x, z, ox, oz, viewDistance - 1);
               boolean toLoad = ChunkMap.m_200878_(x, z, nx, nz, viewDistance - 1);
               if (loaded && !toLoad) {
                  toUnloadSet.add(new Pair(x, z));
               }

               if (!loaded && toLoad) {
                  toLoadSet.add(new Pair(x, z));
               }

               if (loaded && toLoad) {
                  toMaintain.add(new Pair(x, z));
               }
            }
         }
      } else {
         for (int x = ox - viewDistance; x <= ox + viewDistance; x++) {
            for (int z = oz - viewDistance; z <= oz + viewDistance; z++) {
               if (ChunkMap.m_200878_(x, z, ox, oz, viewDistance - 1)) {
                  toUnloadSet.add(new Pair(x, z));
               }
            }
         }

         for (int x = nx - viewDistance; x <= nx + viewDistance; x++) {
            for (int zx = nz - viewDistance; zx <= nz + viewDistance; zx++) {
               if (ChunkMap.m_200878_(x, zx, nx, nz, viewDistance - 1)) {
                  toLoadSet.add(new Pair(x, zx));
               }
            }
         }
      }
   }
}
