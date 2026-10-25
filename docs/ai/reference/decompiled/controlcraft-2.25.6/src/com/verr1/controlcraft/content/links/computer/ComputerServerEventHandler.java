package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.content.links.computer.lua.ComputerDelegateHandler;

public class ComputerServerEventHandler extends ComputerDelegateHandler {
   public ComputerServerEventHandler(ComputerBlockEntity delegate) {
      super(delegate);
   }

   public void onPlayerTouch(int x, int y) {
      if (this.delegate.serverLua != null) {
         this.delegate.serverLua.onPlayerTouch(x, y);
      }
   }

   public void onPlayerWatch(int x, int y) {
      if (this.delegate.serverLua != null) {
         this.delegate.serverLua.onPlayerWatch(x, y);
      }
   }

   public void onServerTick() {
      if (this.delegate.serverLua != null) {
         this.delegate.serverLua.onServerTick();
      }
   }
}
