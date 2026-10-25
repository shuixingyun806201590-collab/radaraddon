package com.verr1.taov.foundation.island.room;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.OptionalLong;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class RoomRegistry extends SavedData {
   public static final String DATA_NAME = "taov_core_room_registry";
   private static final String K_LIST = "Rooms";
   private static final String K_ID = "Id";
   private static final String K_BOUNDS = "Bounds";
   private static final String K_NEXT = "NextId";
   private final Long2ObjectOpenHashMap<RoomBounds> rooms = new Long2ObjectOpenHashMap();
   private long nextId = 0L;

   public OptionalLong tryRegister(BlockPos min, BlockPos max) {
      RoomBounds candidate = new RoomBounds(min, max);
      ObjectIterator id = this.rooms.values().iterator();

      while (id.hasNext()) {
         RoomBounds existing = (RoomBounds)id.next();
         if (existing.overlaps(candidate)) {
            return OptionalLong.empty();
         }
      }

      long idx = this.nextId++;
      this.rooms.put(idx, candidate);
      this.m_77762_();
      return OptionalLong.of(idx);
   }

   public void unregister(long id) {
      if (this.rooms.remove(id) != null) {
         this.m_77762_();
      }
   }

   @Nullable
   public RoomBounds getBounds(long id) {
      return (RoomBounds)this.rooms.get(id);
   }

   @NotNull
   public CompoundTag m_7176_(@NotNull CompoundTag tag) {
      tag.m_128356_("NextId", this.nextId);
      ListTag list = new ListTag();
      this.rooms.long2ObjectEntrySet().forEach(e -> {
         CompoundTag entry = new CompoundTag();
         entry.m_128356_("Id", e.getLongKey());
         entry.m_128365_("Bounds", ((RoomBounds)e.getValue()).serialize());
         list.add(entry);
      });
      tag.m_128365_("Rooms", list);
      return tag;
   }

   private static RoomRegistry load(@NotNull CompoundTag tag) {
      RoomRegistry registry = new RoomRegistry();
      registry.nextId = tag.m_128454_("NextId");
      ListTag list = tag.m_128437_("Rooms", 10);

      for (int i = 0; i < list.size(); i++) {
         CompoundTag entry = list.m_128728_(i);
         long id = entry.m_128454_("Id");
         RoomBounds bounds = RoomBounds.deserialize(entry.m_128469_("Bounds"));
         registry.rooms.put(id, bounds);
      }

      return registry;
   }

   public static RoomRegistry get(ServerLevel level) {
      return (RoomRegistry)level.m_8895_().m_164861_(RoomRegistry::load, RoomRegistry::new, "taov_core_room_registry");
   }
}
