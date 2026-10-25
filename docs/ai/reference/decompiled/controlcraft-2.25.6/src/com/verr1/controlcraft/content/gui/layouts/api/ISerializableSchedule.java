package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.control.PID;
import net.minecraft.nbt.CompoundTag;

public interface ISerializableSchedule {
   NetworkKey SCHEDULE = NetworkKey.create("schedule");

   PID QPID();

   PID PPID();

   void QPID(PID var1);

   void PPID(PID var1);

   default CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("QPID", this.QPID().serialize());
      tag.m_128365_("PPID", this.PPID().serialize());
      return tag;
   }

   default void deserialize(CompoundTag tag) {
      this.QPID(PID.deserialize(tag.m_128469_("QPID")));
      this.PPID(PID.deserialize(tag.m_128469_("PPID")));
   }
}
