package com.verr1.controlcraft.mixinducks;

import net.minecraft.core.SectionPos;

public interface IServerPlayerDuck {
   SectionPos controlcraft$lastSectionPos();

   void controlcraft$setLastSectionPos(SectionPos var1);

   SectionPos controlcraft$getAndSetLastSectionPos(SectionPos var1);
}
