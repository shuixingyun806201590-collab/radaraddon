package com.verr1.taov.foundation.client.lazy_data;

import com.verr1.taov.workers.TimeCache;
import net.minecraft.client.Minecraft;

public abstract class NetworkLazyData<T> {
   private T data;
   private long latestRequestTime = 0L;
   private long cooldownSeconds;

   public NetworkLazyData(T data, long cooldownSeconds) {
      this.data = data;
      this.cooldownSeconds = cooldownSeconds;
   }

   public T fetch() {
      if (TimeCache.time() - this.latestRequestTime > 1000L * this.cooldownSeconds) {
         this.latestRequestTime = TimeCache.time();
         if (Minecraft.m_91087_().m_91403_() != null) {
            this.sendPacket();
         }
      }

      return this.data;
   }

   public T peek() {
      return this.data;
   }

   public abstract void sendPacket();

   public void receive(T data) {
      this.data = data;
   }
}
