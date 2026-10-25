package com.verr1.taov.blocks.hotel;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.island.room.DormUnit;
import com.verr1.taov.foundation.island.room.RoomBounds;
import com.verr1.taov.foundation.island.room.RoomEvalContext;
import com.verr1.taov.foundation.island.room.RoomRegistry;
import com.verr1.taov.foundation.island.room.RoomTypes;
import com.verr1.taov.foundation.island.room.RoomUnit;
import com.verr1.taov.util.TaovCrewUtils;
import com.verr1.taov.util.TaovRoomUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public class HotelBlockEntity extends TaovIslandBase {
   public int maxRooms = 3;
   public List<RoomUnit> rooms = new ArrayList<>();

   public HotelBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::getRooms, this::setRooms, SerializeUtils.ofList(RoomUnit.SER), TaovNetKeys.ROOM);
      this.registerInt(this::getMaxRooms, this::setMaxRooms, TaovNetKeys.MAX_ROOMS);
   }

   public List<BaseCrewNpc> scanCrewInRoom(RoomUnit room) {
      AABB box = room.getAABB(this.level());
      return (List<BaseCrewNpc>)(box == null ? List.of() : new ArrayList<>(this.level().m_45976_(BaseCrewNpc.class, box)));
   }

   public void scanAndAddCrewToRoom(int roomIndex) {
      RoomUnit roomUnit = this.rooms.get(roomIndex);
      if (roomUnit instanceof DormUnit dorm) {
         if (!(dorm.airRatio < 0.3)) {
            if (dorm.crews != null) {
               this.checkRoom(dorm);
               int available = dorm.capacity - dorm.crews.size();
               if (available > 0) {
                  List<BaseCrewNpc> scanned = this.scanCrewInRoom(dorm);
                  List<BaseCrewNpc> toDiscard = new ArrayList<>();

                  for (BaseCrewNpc crew : scanned) {
                     if (available <= 0) {
                        break;
                     }

                     if (!crew.m_213877_()) {
                        if ((double)crew.crewProperties.professionLevel / 8.0 > dorm.comfortableness) {
                           return;
                        }

                        dorm.crews.add(crew.crewProperties);
                        toDiscard.add(crew);
                        available--;
                     }
                  }

                  toDiscard.forEach(Entity::m_146870_);
                  if (!toDiscard.isEmpty()) {
                     this.m_6596_();
                  }
               }
            }
         }
      }
   }

   public void scanAllRoomsForCrews() {
      for (int i = 0; i < this.rooms.size(); i++) {
         this.scanAndAddCrewToRoom(i);
      }
   }

   public void checkOutCrewFromRoom(int roomIndex, int crewIndex) {
      RoomUnit roomUnit = this.rooms.get(roomIndex);
      if (roomUnit instanceof DormUnit dorm) {
         Optional<BlockPos> tryGeneratePos = TaovCrewUtils.findGenerationPos(this.level(), this.m_58899_(), 4);
         if (!tryGeneratePos.isEmpty()) {
            if (dorm.crews != null && crewIndex < dorm.crews.size()) {
               CrewProperties props = dorm.crews.get(crewIndex);
               if (props != null) {
                  BaseCrewNpc crew = TaovCrewUtils.deserializeCrew(props, this.level());
                  BlockPos genPos = tryGeneratePos.get();
                  crew.syncProfession();
                  crew.m_6034_((double)genPos.m_123341_() + 0.5, (double)genPos.m_123342_(), (double)genPos.m_123343_() + 0.5);
                  crew.m_5997_(0.0, 0.2, 0.0);
                  this.level().m_7967_(crew);
                  dorm.crews.remove(crewIndex);
                  this.m_6596_();
               }
            }
         }
      }
   }

   public void createNewRoom(BlockPos a, BlockPos b, RoomTypes type) {
      if (a.m_123333_(this.m_58899_()) <= 96 && b.m_123333_(this.m_58899_()) <= 96) {
         if (this.rooms.size() < this.maxRooms) {
            Optional<RoomUnit> roomOpt = TaovRoomUtil.tryCreateRoom(this.level(), a, b, type);
            roomOpt.ifPresent(this.rooms::add);
            this.m_6596_();
         }
      }
   }

   public void removeRoom(int index) {
      if (index >= 0 && index < this.rooms.size()) {
         if (this.rooms.get(index) instanceof DormUnit dorm && !dorm.crews.isEmpty()) {
            return;
         }

         RoomUnit room = this.rooms.remove(index);
         RoomRegistry.get(this.level()).unregister(room.roomId);
         this.m_6596_();
      }
   }

   public void checkRoom(RoomUnit room) {
      RoomBounds bounds = RoomRegistry.get(this.level()).getBounds(room.roomId);
      if (bounds != null) {
         RoomEvalContext context = TaovRoomUtil.checkRoomForContext(bounds.min, bounds.max, this.level());
         room.updateByContext(context);
         this.m_6596_();
      }
   }

   public void onHotelRemove() {
      RoomRegistry registry = RoomRegistry.get(this.level());

      for (RoomUnit room : this.rooms) {
         registry.unregister(room.roomId);
      }
   }

   public HotelScreenTransfer getScreenTransfer() {
      return new HotelScreenTransfer(this.maxRooms);
   }

   public int getMaxRooms() {
      return this.maxRooms;
   }

   public void setMaxRooms(int maxRooms) {
      this.maxRooms = maxRooms;
   }

   public List<RoomUnit> getRooms() {
      return this.rooms;
   }

   public void setRooms(List<RoomUnit> rooms) {
      this.rooms = rooms;
   }
}
