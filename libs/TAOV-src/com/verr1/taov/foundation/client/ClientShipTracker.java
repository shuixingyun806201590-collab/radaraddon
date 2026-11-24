package com.verr1.taov.foundation.client;

import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.client.lazy_data.ClientShipBooleanData;
import com.verr1.taov.foundation.client.lazy_data.ClientShipVector3dData;
import com.verr1.taov.foundation.client.lazy_data.ClientShipVector4dData;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackVector4dPacket;
import com.verr1.taov.unstable.util.LazyTicker;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.workers.TimeCache;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBi;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.ClientShipTransformProvider;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.ships.properties.ChunkClaim;
import org.valkyrienskies.core.api.ships.properties.IShipActiveChunksSet;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.apigame.world.ClientShipWorldCore;
import org.valkyrienskies.core.impl.game.ChunkClaimImpl;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class ClientShipTracker implements ClientShip {
   private static final HashMap<Long, ClientShipTracker> TRACKERS = new HashMap<>();
   private static final LazyTicker LAZY_ADD_UNTRACKED = new LazyTicker(10, ClientShipTracker::addUntracked);
   private final long id;
   private final ClientShipVector3dData velocity;
   private final ClientShipVector3dData position;
   private final ClientShipVector3dData angularVelocity;
   private final ClientShipVector4dData rotation;
   private final ClientShipBooleanData isAI;
   private boolean notExist = false;
   public String bbName = "";
   public String bbNamespace = "";
   public float bbHpRemain = 1.0F;
   public boolean bbFriendly = false;
   public boolean bbElite = false;
   private long bbUpdatedAt = -1L;
   public Component belongs;
   private String cachedSlug = "";
   private ChunkClaim cachedClaim = null;
   private String cachedClaimDimension = null;
   private ClientShip cachedClient = null;
   private IShipActiveChunksSet cachedChunksSet = null;
   private ShipTransform cachedTransform = null;
   private final ShipTransform wrappedTransform;

   public void updateBlackboard(String name, String namespace, float hpRemain, boolean friendly, boolean elite, Component belongs) {
      this.bbName = name;
      this.bbNamespace = namespace;
      this.bbHpRemain = hpRemain;
      this.bbFriendly = friendly;
      this.bbElite = elite;
      this.bbUpdatedAt = TimeCache.time();
      this.belongs = belongs;
   }

   public boolean hasBlackboard() {
      return !this.bbName.isEmpty() && TimeCache.time() - this.bbUpdatedAt < 10000L;
   }

   public static void addUntracked() {
      vsWorld().getAllShips().forEach(c -> computeIfAbsent(c.getId()));
   }

   @NotNull
   public static ClientShipTracker computeIfAbsent(long id) {
      return TRACKERS.computeIfAbsent(id, ClientShipTracker::new);
   }

   @Nullable
   public static ClientShipTracker get(long id) {
      return TRACKERS.get(id);
   }

   public static Collection<ClientShipTracker> allShips() {
      allLoaded().forEach(ClientShipTracker::computeIfAbsent);
      return Collections.unmodifiableCollection(TRACKERS.values());
   }

   public static List<Long> allLoaded() {
      return vsWorld().getAllShips().stream().<Long>map(Ship::getId).toList();
   }

   public static void remove(long id) {
      Optional.ofNullable(TRACKERS.get(id)).ifPresent(ClientShipTracker::markNotExist);
   }

   public void markNotExist() {
      if (this.id != -1L) {
         TaovMod.LOGGER.info("{} is not exist", this.id);
      }

      this.notExist = true;
   }

   public boolean removed() {
      return this.notExist;
   }

   public boolean isPresent() {
      return this.cachedClient != null;
   }

   public static void allTick() {
      if (Minecraft.m_91087_().f_91073_ != null) {
         try {
            TRACKERS.values().forEach(ClientShipTracker::tick);
            TRACKERS.values().removeIf(ClientShipTracker::removed);
            LAZY_ADD_UNTRACKED.tick();
         } catch (Exception var1) {
         }
      }
   }

   public ClientShipVector3dData velocity() {
      return this.velocity;
   }

   public ClientShipVector3dData position() {
      return this.position;
   }

   public ClientShipVector3dData angularVelocity() {
      return this.angularVelocity;
   }

   public ClientShipVector4dData rotation() {
      return this.rotation;
   }

   private ClientShipTracker(long id) {
      this.id = id;
      this.velocity = new ClientShipVector3dData(id, 2L, ClientShipTrackVector4dPacket.Field.VELOCITY);
      this.position = new ClientShipVector3dData(id, 2L, ClientShipTrackVector4dPacket.Field.POSITION);
      this.angularVelocity = new ClientShipVector3dData(id, 2L, ClientShipTrackVector4dPacket.Field.ANGULAR_VELOCITY);
      this.rotation = new ClientShipVector4dData(id, 2L, ClientShipTrackVector4dPacket.Field.QUATERNION);
      this.isAI = new ClientShipBooleanData(id, 4L, ClientShipTrackVector4dPacket.Field.IS_AI);
      this.wrappedTransform = this.createWrapped();
   }

   public ClientShipBooleanData isAI() {
      return this.isAI;
   }

   private Optional<ClientShip> nullableActual() {
      return Optional.ofNullable(this.cachedClient);
   }

   public static ClientShipWorldCore vsWorld() {
      return VSGameUtilsKt.getShipObjectWorld(Minecraft.m_91087_());
   }

   public void tick() {
      ClientShipWorldCore csc = vsWorld();
      if (csc != null) {
         this.updateCache((ClientShip)csc.getAllShips().getById(this.id));
      }
   }

   public void updateCache(ClientShip ship) {
      this.cachedClient = ship;
      if (ship != null) {
         this.cachedSlug = ship.getSlug();
         this.cachedClaimDimension = ship.getChunkClaimDimension();
         this.cachedClaim = ship.getChunkClaim();
         this.cachedChunksSet = ship.getActiveChunksSet();
         this.cachedTransform = ship.getTransform();
      }
   }

   @NotNull
   public AABBdc getRenderAABB() {
      return (AABBdc)this.nullableActual().<AABBdc>map(ClientShip::getRenderAABB).map(TaovMathUtils::nonNan).orElse(new AABBd());
   }

   @NotNull
   public ShipTransform getRenderTransform() {
      return this.nullableActual().<ShipTransform>map(ClientShip::getRenderTransform).orElse(ShipTransformImpl.Companion.createEmpty());
   }

   @Nullable
   public ClientShipTransformProvider getTransformProvider() {
      return this.nullableActual().<ClientShipTransformProvider>map(ClientShip::getTransformProvider).orElse(null);
   }

   public void setTransformProvider(@Nullable ClientShipTransformProvider clientShipTransformProvider) {
      this.nullableActual().ifPresent(s -> s.setTransformProvider(clientShipTransformProvider));
   }

   public long getId() {
      return (R)this.id;
   }

   @Nullable
   public String getSlug() {
      return this.cachedSlug;
   }

   @NotNull
   public ShipTransform getTransform() {
      return this.nullableActual().<ShipTransform>map(Ship::getTransform).orElse(this.wrappedTransform);
   }

   @NotNull
   public ShipTransform getPrevTickTransform() {
      return this.nullableActual().<ShipTransform>map(Ship::getPrevTickTransform).orElse(this.wrappedTransform);
   }

   @NotNull
   public ChunkClaim getChunkClaim() {
      return this.nullableActual().<ChunkClaim>map(Ship::getChunkClaim).orElseGet(this::getCachedClaim);
   }

   @NotNull
   public ChunkClaim getCachedClaim() {
      return Optional.ofNullable(this.cachedClaim).orElse(ChunkClaimImpl.a.a(0, 0));
   }

   @NotNull
   public String getChunkClaimDimension() {
      return this.nullableActual().<String>map(Ship::getChunkClaimDimension).orElseGet(this::getCachedChunkClaimDimension);
   }

   @NotNull
   public String getCachedChunkClaimDimension() {
      return Optional.ofNullable(this.cachedClaimDimension).orElse("cached chunk claim dimension not present");
   }

   public void setChunkClaimDimension(@NotNull String s) {
      this.nullableActual().ifPresent(sp -> sp.setChunkClaimDimension(s));
   }

   @NotNull
   public AABBdc getWorldAABB() {
      return this.nullableActual().<AABBdc>map(Ship::getWorldAABB).orElse(new AABBd());
   }

   @Nullable
   public AABBic getShipAABB() {
      return this.nullableActual().<AABBic>map(Ship::getShipAABB).orElse(new AABBi());
   }

   @NotNull
   public Vector3dc getVelocity() {
      return this.nullableActual().<Vector3dc>map(Ship::getVelocity).orElse(this.velocity.fetch());
   }

   @NotNull
   public Vector3dc getOmega() {
      return this.nullableActual().<Vector3dc>map(Ship::getOmega).orElse(this.angularVelocity.fetch());
   }

   @NotNull
   public IShipActiveChunksSet getActiveChunksSet() {
      return this.nullableActual().<IShipActiveChunksSet>map(Ship::getActiveChunksSet).orElseGet(this::getCachedActiveChunksSet);
   }

   @NotNull
   public IShipActiveChunksSet getCachedActiveChunksSet() {
      return Optional.ofNullable(this.cachedChunksSet).orElseThrow(() -> new IllegalArgumentException("Client Ship Not Present"));
   }

   public ShipTransform createWrapped() {
      return new ShipTransform() {
         @NotNull
         public Vector3dc getPositionInWorld() {
            return ClientShipTracker.this.position.fetch();
         }

         @NotNull
         public Vector3dc getPositionInShip() {
            return Optional.ofNullable(ClientShipTracker.this.cachedTransform).<Vector3dc>map(ShipTransform::getPositionInShip).orElse(new Vector3d());
         }

         @NotNull
         public Quaterniondc getShipToWorldRotation() {
            return ClientShipTracker.this.rotation.fetch();
         }

         @NotNull
         public Vector3dc getShipToWorldScaling() {
            return Optional.ofNullable(ClientShipTracker.this.cachedTransform)
               .<Vector3dc>map(ShipTransform::getShipToWorldScaling)
               .orElse(new Vector3d(1.0, 1.0, 1.0));
         }

         @NotNull
         public Matrix4dc getShipToWorld() {
            return Optional.ofNullable(ClientShipTracker.this.cachedTransform).<Matrix4dc>map(ShipTransform::getShipToWorld).orElse(new Matrix4d());
         }

         @NotNull
         public Matrix4dc getWorldToShip() {
            return Optional.ofNullable(ClientShipTracker.this.cachedTransform).<Matrix4dc>map(ShipTransform::getWorldToShip).orElse(new Matrix4d());
         }

         @NotNull
         public Vector3d transformDirectionNoScalingFromShipToWorld(@NotNull Vector3dc vector3dc, @NotNull Vector3d vector3d) {
            throw new UnsupportedOperationException("not implemented");
         }

         @NotNull
         public Vector3d transformDirectionNoScalingFromWorldToShip(@NotNull Vector3dc vector3dc, @NotNull Vector3d vector3d) {
            throw new UnsupportedOperationException("not implemented");
         }

         @NotNull
         public AABBdc createEmptyAABB() {
            return new AABBd();
         }
      };
   }
}
