package com.verr1.taov.blocks.cannon_control.big_cannon;

import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.unstable.targeting.IAITarget;
import com.verr1.taov.util.TaovAIUtils;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBi;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class AITarget implements INonNullAITarget {
   private IAITarget wrapped = null;
   private Vector3dc latestQueryPosition = new Vector3d();
   private AABBd lastestAABB = new AABBd();
   private TargetStatus targetStatus = TargetStatus.NO_TARGET;
   private long latestSelectedShip = -1L;
   private UUID latestSelectedEntityUUID = null;

   @Override
   public TargetStatus status() {
      return this.targetStatus;
   }

   public long latestSelectedShip() {
      return this.latestSelectedShip;
   }

   public UUID latestSelectedEntityUUID() {
      return this.latestSelectedEntityUUID;
   }

   @NotNull
   @Override
   public Vector3dc position() {
      this.latestQueryPosition = Optional.ofNullable(this.wrapped).map(IAITarget::position).orElse(this.latestQueryPosition);
      return this.latestQueryPosition;
   }

   @NotNull
   @Override
   public Vector3dc velocity() {
      return Optional.ofNullable(this.wrapped).map(IAITarget::velocity).orElse(new Vector3d());
   }

   public void setAsPlayer(ServerPlayer player) {
      this.targetStatus = TargetStatus.PLAYER;
      this.lastestAABB.set(VectorConversionsMCKt.toJOML(player.m_20191_()));
      this.latestSelectedEntityUUID = player.m_20148_();
      this.wrapped = INonNullAITarget.ofDraggablePlayer(player);
   }

   public void setAsShip(Ship ship) {
      this.targetStatus = TargetStatus.SHIP;
      AABBic sAABB = Optional.ofNullable(ship.getShipAABB()).orElse(new AABBi());
      this.latestSelectedShip = ship.getId();
      this.lastestAABB = new AABBd(
         (double)sAABB.minX(), (double)sAABB.minY(), (double)sAABB.minZ(), (double)sAABB.maxX(), (double)sAABB.maxY(), (double)sAABB.maxZ()
      );
      this.wrapped = IAITarget.ofShip(ship.getId());
   }

   public void setAsPosition(Vector3dc position) {
      this.targetStatus = TargetStatus.FIXED;
      this.lastestAABB.set(new AABBd());
      this.wrapped = IAITarget.ofFixed(position);
   }

   public void setAsWaypoint(Vector3dc position) {
      this.targetStatus = TargetStatus.FIXED_WAYPOINT;
      this.lastestAABB.set(new AABBd());
      this.wrapped = IAITarget.ofFixed(position);
   }

   public void setWrapped(IAITarget wrapped) {
      this.targetStatus = TargetStatus.WRAPPED;
      this.lastestAABB.set(new AABBd());
      this.wrapped = wrapped;
   }

   public void setArbitrary(Vector3dc blockPositionShip, ServerLevel level, TargetStatus any) {
      this.targetStatus = any;
      this.lastestAABB.set(new AABBd());
      Ship ship = VSGameUtilsKt.getShipManagingPos(level, blockPositionShip);
      if (ship != null) {
         this.latestSelectedShip = ship.getId();
         AABBic sAABB = Optional.ofNullable(ship.getShipAABB()).orElse(new AABBi());
         this.lastestAABB = new AABBd(
            (double)sAABB.minX(), (double)sAABB.minY(), (double)sAABB.minZ(), (double)sAABB.maxX(), (double)sAABB.maxY(), (double)sAABB.maxZ()
         );
      }

      this.wrapped = IAITarget.ofShipLocation(blockPositionShip, level);
   }

   public void setAsShipLocation(Vector3dc blockPositionShip, ServerLevel level) {
      this.targetStatus = TargetStatus.SHIP_LOCATION;
      this.lastestAABB.set(new AABBd());
      this.wrapped = IAITarget.ofShipLocation(blockPositionShip, level);
   }

   @Override
   public void clear() {
      this.wrapped = null;
      this.targetStatus = TargetStatus.NO_TARGET;
   }

   @Override
   public AABBdc aabb() {
      return TaovAIUtils.moveTo(this.lastestAABB, this.position());
   }

   @Override
   public boolean isRemoved() {
      return this.wrapped == null ? true : this.wrapped.isRemoved();
   }
}
