package com.verr1.controlcraft.foundation.managers;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.camera.CameraBoundFakePlayer;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IServerPlayerDuck;
import java.util.HashMap;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.apigame.world.IPlayer;

public class ServerCameraManager {
   private static final HashMap<UUID, WorldBlockPos> player2Camera = new HashMap<>();
   private static final HashMap<WorldBlockPos, UUID> camera2Player = new HashMap<>();
   private static final HashMap<UUID, Vec3> player2CameraPos = new HashMap<>();
   private static final UUID RANDOM_UUID = UUID.randomUUID();

   public static void registerUser(WorldBlockPos cameraPos, ServerPlayer player) {
      player2Camera.put(player.m_20148_(), cameraPos);
      camera2Player.put(cameraPos, player.m_20148_());
      if (player instanceof IServerPlayerDuck duck) {
         duck.controlcraft$setLastSectionPos(SectionPos.m_123199_(player.m_20183_()));
      }
   }

   public static void remove(WorldBlockPos pos) {
      UUID player = camera2Player.get(pos);
      player2CameraPos.remove(player);
      player2Camera.remove(player);
      camera2Player.remove(pos);
   }

   public static void updateCachedCameraPosition(ServerPlayer user, Vec3 latest) {
      player2CameraPos.put(user.m_20148_(), latest);
   }

   public static Vec3 getCachedCameraOrPlayerPosition(ServerPlayer user) {
      return Optional.ofNullable(player2CameraPos.get(user.m_20148_())).orElse(user.m_20182_());
   }

   public static boolean isRegistered(WorldBlockPos pos) {
      return camera2Player.containsKey(pos);
   }

   public static boolean isRegistered(UUID player) {
      return player2Camera.containsKey(player);
   }

   public static void remove(UUID player) {
      WorldBlockPos pos = player2Camera.get(player);
      player2CameraPos.remove(player);
      player2Camera.remove(player);
      camera2Player.remove(pos);
   }

   @Nullable
   public static ServerPlayer getUser(WorldBlockPos pos) {
      return Optional.ofNullable(ControlCraftServer.INSTANCE)
         .<PlayerList>map(MinecraftServer::m_6846_)
         .map(list -> list.m_11259_(camera2Player.get(pos)))
         .orElse(null);
   }

   @NotNull
   public static UUID getUserUUID(WorldBlockPos pos) {
      return Optional.ofNullable(ControlCraftServer.INSTANCE)
         .<PlayerList>map(MinecraftServer::m_6846_)
         .map(list -> list.m_11259_(camera2Player.get(pos)))
         .<UUID>map(Entity::m_20148_)
         .orElse(RANDOM_UUID);
   }

   public static Set<IPlayer> getAllWatchers() {
      return player2Camera.values()
         .stream()
         .map(p -> BlockEntityGetter.INSTANCE.getBlockEntityAt(p, CameraBlockEntity.class).orElse(null))
         .filter(Objects::nonNull)
         .map(CameraBlockEntity::watcher)
         .filter(Objects::nonNull)
         .map(CameraBoundFakePlayer::toMinecraftPlayer)
         .collect(Collectors.toSet());
   }

   @Nullable
   public static WorldBlockPos getCamera(ServerPlayer player) {
      return player2Camera.get(player.m_20148_());
   }

   public static Vec3 getCameraOrPlayerPos(ServerPlayer player) {
      return Optional.ofNullable(getCamera(player))
         .flatMap(p -> BlockEntityGetter.INSTANCE.getBlockEntityAt(p.globalPos(), CameraBlockEntity.class))
         .map(CameraBlockEntity::getCameraPosition)
         .map(ValkyrienSkies::toMinecraft)
         .orElse(player.m_20182_());
   }

   @NotNull
   public static ChunkPos getCameraOrPlayerChunkPos(ServerPlayer player) {
      return new ChunkPos(BlockPos.m_274446_(getCameraOrPlayerPos(player)));
   }

   @NotNull
   public static SectionPos getCameraOrPlayerSection(ServerPlayer player) {
      return SectionPos.m_123199_(BlockPos.m_274446_(getCameraOrPlayerPos(player)));
   }

   @Nullable
   public static ChunkPos getCameraChunk(ServerPlayer player) {
      return isRegistered(player.m_20148_()) ? new ChunkPos(player2Camera.get(player.m_20148_()).pos()) : null;
   }

   public static boolean hasNearByCamera(Vec3 position) {
      for (WorldBlockPos pos : camera2Player.keySet()) {
         if (pos.pos().m_252807_().m_82554_(position) < 160.0) {
            return true;
         }
      }

      return false;
   }
}
