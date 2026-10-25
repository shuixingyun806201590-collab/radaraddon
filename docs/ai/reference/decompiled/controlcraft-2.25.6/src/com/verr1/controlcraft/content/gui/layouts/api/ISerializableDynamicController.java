package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.foundation.data.control.PID;
import net.minecraft.nbt.CompoundTag;

public interface ISerializableDynamicController {
   void PID(PID var1);

   PID PID();

   default CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      PID pid = this.PID();
      tag.m_128347_("p", pid.p());
      tag.m_128347_("i", pid.i());
      tag.m_128347_("d", pid.d());
      return tag;
   }

   default void deserialize(CompoundTag tag) {
      this.PID(new PID(tag.m_128459_("p"), tag.m_128459_("i"), tag.m_128459_("d")));
   }
}
