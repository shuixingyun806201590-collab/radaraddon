package com.verr1.taov.mixin.gameplay;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.verr1.taov.TaovServer;
import com.verr1.taov.blocks.loader.ReloadCapabilityAdapters;
import com.verr1.taov.events.game_events.GameEventListenerToken;
import com.verr1.taov.mixinduck.EventListenerInjection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({SmartBlockEntity.class})
public class MixinSmartBlockEntity implements EventListenerInjection {
   @Inject(
      method = {"lazyTick"},
      at = {@At("TAIL")},
      remap = false
   )
   void listenItemHandler(CallbackInfo ci) {
      SmartBlockEntity sb = SmartBlockEntity.class.cast(this);
      if (ReloadCapabilityAdapters.whiteListed(sb)) {
         this.taovmod$activeListenGame();
      }
   }

   @Unique
   public void taovmod$activeListenGame() {
      SmartBlockEntity sb = SmartBlockEntity.class.cast(this);
      GameEventListenerToken token = GameEventListenerToken.of(sb.m_58904_(), sb.m_58899_());
      if (token != null) {
         TaovServer.GAME_EVENT_BUS.activateListener(token, this);
      }
   }
}
