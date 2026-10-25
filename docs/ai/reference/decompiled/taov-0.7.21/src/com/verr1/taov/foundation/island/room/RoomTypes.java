package com.verr1.taov.foundation.island.room;

public enum RoomTypes {
   DORM {
      @Override
      public RoomUnit createInstance() {
         return new DormUnit();
      }
   },
   GUEST {
      @Override
      public RoomUnit createInstance() {
         return new RoomUnit();
      }
   },
   RESTAURANT {
      @Override
      public RoomUnit createInstance() {
         return new RoomUnit();
      }
   };

   public abstract RoomUnit createInstance();
}
