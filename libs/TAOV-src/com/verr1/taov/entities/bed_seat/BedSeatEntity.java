package com.verr1.taov.entities.bed_seat;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.verr1.taov.index.TaovEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class BedSeatEntity extends SeatEntity {
   private BlockPos bedPos = BlockPos.f_121853_;

   public BedSeatEntity(EntityType<?> type, Level level) {
      super(type, level);
      this.f_19794_ = true;
   }

   public static void sitDown(Level world, BlockPos bedHeadPos, Entity entity) {
      if (!world.f_46443_) {
         long shipId = -1L;
         if (world instanceof ServerLevel serverLevel) {
            LoadedServerShip ship = VSGameUtilsKt.getShipObjectManagingPos(serverLevel, bedHeadPos);
            if (ship != null) {
               shipId = ship.getId();
            }
         }

         BedSeatEntity seat = new BedSeatEntity((EntityType<?>)TaovEntities.BED_SEAT.get(), world);
         seat.bedPos = bedHeadPos;
         seat.m_6034_((double)bedHeadPos.m_123341_() + 0.5, (double)bedHeadPos.m_123342_() + 0.3125, (double)bedHeadPos.m_123343_() + 0.5);
         world.m_7967_(seat);
         entity.m_7998_(seat, true);
      }
   }

   public void m_8119_() {
      if (!this.m_9236_().f_46443_) {
         boolean blockPresent = this.m_9236_().m_8055_(this.bedPos).m_60734_() instanceof BedBlock;
         if (!this.m_20160_() || !blockPresent) {
            this.m_146870_();
         }
      }
   }

   protected void m_20348_(Entity passenger) {
      super.m_20348_(passenger);
      if (passenger instanceof LivingEntity living) {
         living.m_20124_(Pose.SLEEPING);
         float yaw = this.m_146908_();
         passenger.m_146922_(yaw);
         living.f_20885_ = yaw;
         living.f_20883_ = yaw;
         living.m_21250_(this.bedPos);
      }
   }

   protected void m_20351_(Entity passenger) {
      super.m_20351_(passenger);
      if (passenger instanceof LivingEntity living && living.m_20089_() == Pose.SLEEPING) {
         living.m_20124_(Pose.STANDING);
         living.m_21258_();
      }
   }

   protected void m_7380_(CompoundTag tag) {
      tag.m_128356_("BedPos", this.bedPos.m_121878_());
   }

   protected void m_7378_(CompoundTag tag) {
      this.bedPos = BlockPos.m_122022_(tag.m_128454_("BedPos"));
   }

   public void writeSpawnData(FriendlyByteBuf buffer) {
      buffer.writeLong(this.bedPos.m_121878_());
   }

   public void readSpawnData(FriendlyByteBuf buffer) {
      this.bedPos = BlockPos.m_122022_(buffer.readLong());
   }
}
