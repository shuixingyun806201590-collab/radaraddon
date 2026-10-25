package com.verr1.taov.experimental_quest.event;

import net.minecraft.server.level.ServerLevel;

public interface QuestEvent {
   String typeId();

   ServerLevel level();
}
