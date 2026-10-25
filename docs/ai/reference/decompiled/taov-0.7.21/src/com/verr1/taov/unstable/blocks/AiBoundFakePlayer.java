package com.verr1.taov.unstable.blocks;

import com.mojang.authlib.GameProfile;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.taov.unstable.AIServer;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.apigame.world.IPlayer;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.MinecraftPlayer;

public class AiBoundFakePlayer extends FakePlayer {
   public static final Set<AiBoundFakePlayer> INSTANCES = new HashSet<>();
   private boolean isValid = false;
   private final int live = 30;
   private long ownerId = -1L;
   private int liveCounter = 30;

   public AiBoundFakePlayer(ServerLevel level, long ownerId) {
      super(level, new GameProfile(UUID.randomUUID(), "AiBoundFakePlayer"));
      this.ownerId = ownerId;
   }

   public boolean isInPool() {
      return AIServer.MANAGER.isInPool(this.ownerId);
   }

   public AiBoundFakePlayer(ServerShip ship) {
      this(level(ship), ship.getId());
   }

   public static ServerLevel level(ServerShip ship) {
      ResourceKey<Level> key = VSGameUtilsKt.getResourceKey(ship.getChunkClaimDimension());
      ServerLevel level = ControlCraftServer.INSTANCE.m_129880_(key);
      return level == null ? ControlCraftServer.OVERWORLD : level;
   }

   public void reset() {
      this.isValid = true;
      this.m_146912_();
   }

   private ServerLevel getLevel() {
      return Optional.of(this.m_284548_()).orElse(null);
   }

   public void activate() {
      this.liveCounter = 30;
      if (!this.getLevel().m_6907_().contains(this)) {
         this.addToLevel();
      }
   }

   public void addToLevel() {
      this.reset();
      INSTANCES.add(this);
      this.getLevel().m_7967_(this);
   }

   public boolean valid() {
      return this.isValid;
   }

   public void dump() {
      INSTANCES.remove(this);
      this.isValid = false;
      this.m_142687_(RemovalReason.DISCARDED);
   }

   @Nullable
   protected ServerShip getShip() {
      return AIServer.MANAGER.getShipOf(this.ownerId).orElse(null);
   }

   public void m_8119_() {
      if (this.liveCounter >= -1) {
         if (this.liveCounter-- < 0) {
            this.dump();
         }

         ServerShip ship = this.getShip();
         if (ship != null) {
            if (this.getLevel().m_6907_().contains(this)) {
               Vector3dc p = ship.getTransform().getPositionInWorld();
               this.m_6027_(p.x(), p.y(), p.z());
               this.getLevel().m_7726_().m_8385_(this);
            }
         }
      }
   }

   public static Set<IPlayer> getAllWatchers() {
      return INSTANCES.stream().map(AiBoundFakePlayer::toMinecraftPlayer).collect(Collectors.toSet());
   }

   public MinecraftPlayer toMinecraftPlayer() {
      return new MinecraftPlayer(this);
   }
}
