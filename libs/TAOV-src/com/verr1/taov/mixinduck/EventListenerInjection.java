package com.verr1.taov.mixinduck;

import com.verr1.taov.events.game_events.EventListener;
import com.verr1.taov.events.game_events.ReloadRequestEvent;
import net.minecraft.world.level.block.entity.BlockEntity;

public interface EventListenerInjection {
   @EventListener
   default void taovmod$requestReloadDestinationCandidate(ReloadRequestEvent event) {
      if (this instanceof BlockEntity blockEntity) {
         if (blockEntity.m_58904_() != null && blockEntity.m_58904_() == event.reloader().m_58904_()) {
            event.requestDestination(blockEntity.m_58899_());
         }
      }
   }

   @EventListener
   default void taovmod$requestReloadSourceCandidate(ReloadRequestEvent event) {
      if (this instanceof BlockEntity blockEntity) {
         if (blockEntity.m_58904_() != null && blockEntity.m_58904_() == event.reloader().m_58904_()) {
            event.requestSource(blockEntity.m_58899_());
         }
      }
   }
}
