package com.verr1.taov.entities.forbes_aa;

import com.verr1.taov.blocks.forbes_aa.ForbesAAGunBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity.MoveFunction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedShip;
import org.valkyrienskies.core.apigame.world.ShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;
import org.valkyrienskies.mod.common.entity.ShipMountedToDataProvider;

public class ForbesAASeatEntity extends Entity implements ShipMountedToDataProvider {
   private static final EntityDataAccessor<BlockPos> CONTROLLER_POS = SynchedEntityData.m_135353_(ForbesAASeatEntity.class, EntityDataSerializers.f_135038_);
   private static final EntityDataAccessor<Long> SHIP_ID = SynchedEntityData.m_135353_(ForbesAASeatEntity.class, EntityDataSerializers.f_244073_);

   public ForbesAASeatEntity(EntityType<?> type, Level level) {
      super(type, level);
      this.f_19794_ = true;
      this.m_20242_(true);
   }

   public void setController(BlockPos pos, long shipId) {
      this.f_19804_.m_135381_(CONTROLLER_POS, pos.m_7949_());
      this.f_19804_.m_135381_(SHIP_ID, shipId);
   }

   public BlockPos controllerPos() {
      return (BlockPos)this.f_19804_.m_135370_(CONTROLLER_POS);
   }

   public long shipId() {
      return (Long)this.f_19804_.m_135370_(SHIP_ID);
   }

   @Nullable
   public ForbesAAGunBlockEntity controller() {
      if (this.m_9236_() == null) {
         return null;
      } else {
         return this.m_9236_().m_7702_(this.controllerPos()) instanceof ForbesAAGunBlockEntity gun ? gun : null;
      }
   }

   protected void m_8097_() {
      this.f_19804_.m_135372_(CONTROLLER_POS, BlockPos.f_121853_);
      this.f_19804_.m_135372_(SHIP_ID, -1L);
   }

   public void m_8119_() {
      super.m_8119_();
      this.m_20256_(Vec3.f_82478_);
      ForbesAAGunBlockEntity gun = this.controller();
      if (gun != null && gun.running()) {
         Vector3dc seat = gun.seatPositionWorld(1.0F);
         this.m_6034_(seat.x(), seat.y(), seat.z());
      } else {
         if (!this.m_9236_().f_46443_) {
            this.m_146870_();
         }
      }
   }

   public void m_19956_(Entity passenger, MoveFunction moveFunction) {
      if (this.m_20363_(passenger)) {
         ForbesAAGunBlockEntity gun = this.controller();
         if (gun == null) {
            super.m_19956_(passenger, moveFunction);
         } else {
            Vector3dc seat = gun.seatPositionWorld(1.0F);
            moveFunction.m_20372_(passenger, seat.x(), seat.y(), seat.z());
         }
      }
   }

   public Vec3 m_7688_(LivingEntity living) {
      ForbesAAGunBlockEntity gun = this.controller();
      if (gun == null) {
         return super.m_7688_(living);
      } else {
         BlockPos pos = gun.getDismountPositionForContraption(null);
         Vector3dc world = gun.transformPositionToWorld(new Vector3d((double)pos.m_123341_() + 0.5, (double)pos.m_123342_(), (double)pos.m_123343_() + 0.5));
         return new Vec3(world.x(), world.y(), world.z());
      }
   }

   public ShipMountedToData provideShipMountedToData(Entity entity, Float partialTicks) {
      long id = this.shipId();
      if (id < 0L) {
         return null;
      } else {
         ForbesAAGunBlockEntity gun = this.controller();
         if (gun == null) {
            return null;
         } else {
            ShipWorldCore shipWorld = VSGameUtilsKt.getShipObjectWorld(this.m_9236_());
            if (shipWorld == null) {
               return null;
            } else if (shipWorld.getAllShips().getById(id) instanceof LoadedShip loadedShip) {
               float partial = partialTicks == null ? 1.0F : partialTicks;
               return new ShipMountedToData(loadedShip, gun.seatPositionShip(partial));
            } else {
               return null;
            }
         }
      }
   }

   protected void m_7378_(CompoundTag tag) {
      if (tag.m_128441_("ControllerPos")) {
         this.f_19804_.m_135381_(CONTROLLER_POS, BlockPos.m_122022_(tag.m_128454_("ControllerPos")));
      }

      this.f_19804_.m_135381_(SHIP_ID, tag.m_128454_("ShipId"));
   }

   protected void m_7380_(CompoundTag tag) {
      tag.m_128356_("ControllerPos", this.controllerPos().m_121878_());
      tag.m_128356_("ShipId", this.shipId());
   }

   public boolean m_6087_() {
      return false;
   }

   public boolean m_6094_() {
      return false;
   }

   protected boolean m_7310_(Entity passenger) {
      return this.m_20197_().isEmpty();
   }
}
