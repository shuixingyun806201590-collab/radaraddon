package com.verr1.taov.unstable.blocks.schematic;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBi;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.ServerShipTransformProvider;
import org.valkyrienskies.core.api.ships.properties.ChunkClaim;
import org.valkyrienskies.core.api.ships.properties.IShipActiveChunksSet;
import org.valkyrienskies.core.api.ships.properties.ShipInertiaData;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

public class DummyServerShip implements ServerShip {
   public boolean getEnableKinematicVelocity() {
      return false;
   }

   @Nullable
   public String getSlug() {
      return "";
   }

   public void setSlug(@Nullable String s) {
   }

   @NotNull
   public ShipInertiaData getInertiaData() {
      throw new UnsupportedOperationException();
   }

   public boolean isStatic() {
      return true;
   }

   public void setStatic(boolean b) {
   }

   public void setEnableKinematicVelocity(boolean b) {
   }

   @Nullable
   public ServerShipTransformProvider getTransformProvider() {
      throw new UnsupportedOperationException();
   }

   public void setTransformProvider(@Nullable ServerShipTransformProvider serverShipTransformProvider) {
   }

   public <T> void saveAttachment(@NotNull Class<T> aClass, @Nullable T t) {
   }

   @Nullable
   public <T> T getAttachment(@NotNull Class<T> aClass) {
      return null;
   }

   public long getId() {
      return -2L;
   }

   @NotNull
   public ShipTransform getTransform() {
      throw new UnsupportedOperationException();
   }

   @NotNull
   public ShipTransform getPrevTickTransform() {
      throw new UnsupportedOperationException();
   }

   @NotNull
   public ChunkClaim getChunkClaim() {
      throw new UnsupportedOperationException();
   }

   @NotNull
   public String getChunkClaimDimension() {
      throw new UnsupportedOperationException();
   }

   public void setChunkClaimDimension(@NotNull String s) {
   }

   @NotNull
   public AABBdc getWorldAABB() {
      return new AABBd();
   }

   @Nullable
   public AABBic getShipAABB() {
      return new AABBi();
   }

   @NotNull
   public Vector3dc getVelocity() {
      return new Vector3d();
   }

   @NotNull
   public Vector3dc getOmega() {
      return new Vector3d();
   }

   @NotNull
   public IShipActiveChunksSet getActiveChunksSet() {
      throw new UnsupportedOperationException();
   }
}
